package com.cefet.liftly.websocket;

import com.cefet.liftly.service.AuthTokenService;
import com.cefet.liftly.service.MensagemService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Chat em tempo real. Protocolo (JSON, um objeto por mensagem de texto):
 *
 * cliente -> servidor
 *   {"type":"auth","token":"..."}                                     primeira mensagem, obrigatória
 *   {"type":"join","grupoId":"..."} / {"type":"leave","grupoId":"..."}
 *   {"type":"send","grupoId":"...","texto":"...","imagem":"data:...","chave":"..."}
 *   {"type":"ping"}
 *
 * servidor -> cliente
 *   {"type":"auth_ok","usuarioId":"..."}
 *   {"type":"joined","grupoId":"..."}
 *   {"type":"message","mensagem":{...}}                               nova mensagem do grupo
 *   {"type":"ack","chave":"...","mensagem":{...}}                      confirmação para quem enviou
 *   {"type":"error","code":"...","message":"...","chave":"...","grupoId":"..."}
 *   {"type":"pong"}
 *
 * O token vai na primeira mensagem (e não na URL) para não aparecer em logs de proxy.
 */
@Component
public class ChatWebSocketHandler extends TextWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(ChatWebSocketHandler.class);
    public static final CloseStatus NAO_AUTORIZADO = new CloseStatus(4401, "unauthorized");
    private static final long TEMPO_PARA_AUTENTICAR_SEGUNDOS = 10;

    private final ChatSessoes sessoes;
    private final AuthTokenService authTokenService;
    private final MensagemService mensagemService;
    private final ObjectMapper objectMapper;
    private final ScheduledExecutorService agendador = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "chat-ws-auth-timeout");
        t.setDaemon(true);
        return t;
    });

    public ChatWebSocketHandler(ChatSessoes sessoes, AuthTokenService authTokenService,
                                MensagemService mensagemService, ObjectMapper objectMapper) {
        this.sessoes = sessoes;
        this.authTokenService = authTokenService;
        this.mensagemService = mensagemService;
        this.objectMapper = objectMapper;
    }

    @PreDestroy
    void encerrar() {
        agendador.shutdownNow();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        ChatSessoes.Conexao conexao = sessoes.registrar(session);
        agendador.schedule(() -> {
            if (!conexao.autenticada()) sessoes.fechar(conexao, NAO_AUTORIZADO);
        }, TEMPO_PARA_AUTENTICAR_SEGUNDOS, TimeUnit.SECONDS);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        ChatSessoes.Conexao conexao = sessoes.obter(session);
        if (conexao == null) return;

        JsonNode corpo;
        try {
            corpo = objectMapper.readTree(message.getPayload());
        } catch (Exception e) {
            erro(conexao, "INVALID_DATA", "Mensagem inválida.", null, null);
            return;
        }
        String tipo = texto(corpo, "type");

        if ("auth".equals(tipo)) {
            autenticar(conexao, texto(corpo, "token"));
            return;
        }
        if (!conexao.autenticada()) {
            sessoes.fechar(conexao, NAO_AUTORIZADO);
            return;
        }

        switch (tipo == null ? "" : tipo) {
            case "ping" -> sessoes.enviar(conexao, Map.of("type", "pong"));
            case "join" -> entrar(conexao, texto(corpo, "grupoId"));
            case "leave" -> {
                String grupoId = texto(corpo, "grupoId");
                if (grupoId != null) sessoes.sair(conexao, grupoId);
            }
            case "send" -> enviar(conexao, corpo);
            default -> erro(conexao, "INVALID_DATA", "Tipo de mensagem desconhecido.", null, null);
        }
    }

    private void autenticar(ChatSessoes.Conexao conexao, String token) {
        var usuarioId = authTokenService.validar(token);
        if (usuarioId.isEmpty()) {
            erro(conexao, "UNAUTHORIZED", "Sua sessão expirou. Entre novamente para continuar.", null, null);
            sessoes.fechar(conexao, NAO_AUTORIZADO);
            return;
        }
        conexao.autenticar(usuarioId.get());
        sessoes.enviar(conexao, Map.of("type", "auth_ok", "usuarioId", usuarioId.get()));
    }

    private void entrar(ChatSessoes.Conexao conexao, String grupoId) {
        if (grupoId == null || grupoId.isBlank()) {
            erro(conexao, "INVALID_DATA", "Grupo não informado.", null, null);
            return;
        }
        if (!mensagemService.ehMembro(grupoId, conexao.getUsuarioId())) {
            erro(conexao, "FORBIDDEN", "Você não faz parte deste grupo.", null, grupoId);
            return;
        }
        sessoes.inscrever(conexao, grupoId);
        sessoes.enviar(conexao, Map.of("type", "joined", "grupoId", grupoId));
    }

    private void enviar(ChatSessoes.Conexao conexao, JsonNode corpo) {
        String chave = texto(corpo, "chave");
        String grupoId = texto(corpo, "grupoId");
        try {
            if (grupoId == null || grupoId.isBlank()) {
                throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Grupo não informado.");
            }
            String texto = texto(corpo, "texto");
            if (texto != null && texto.length() > 1000) {
                throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                        "A mensagem deve ter no máximo 1000 caracteres.");
            }
            var resultado = mensagemService.enviar(grupoId, conexao.getUsuarioId(), chave, texto, texto(corpo, "imagem"));
            Map<String, Object> ack = new LinkedHashMap<>();
            ack.put("type", "ack");
            ack.put("chave", chave);
            ack.put("mensagem", resultado.mensagem());
            sessoes.enviar(conexao, ack);
        } catch (ResponseStatusException e) {
            String motivo = e.getStatusCode().is5xxServerError() || e.getReason() == null
                    ? "Não foi possível enviar a mensagem. Tente novamente." : e.getReason();
            erro(conexao, "REQUEST_ERROR", motivo, chave, grupoId);
        } catch (Exception e) {
            log.error("Falha ao enviar mensagem pelo WebSocket", e);
            erro(conexao, "SERVER_ERROR", "Não foi possível enviar a mensagem. Tente novamente.", chave, grupoId);
        }
    }

    private void erro(ChatSessoes.Conexao conexao, String codigo, String mensagem, String chave, String grupoId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "error");
        payload.put("code", codigo);
        payload.put("message", mensagem);
        if (chave != null) payload.put("chave", chave);
        if (grupoId != null) payload.put("grupoId", grupoId);
        sessoes.enviar(conexao, payload);
    }

    private String texto(JsonNode no, String campo) {
        JsonNode valor = no.get(campo);
        return valor == null || valor.isNull() ? null : valor.asText();
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("Erro de transporte no chat", exception);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessoes.remover(session);
    }
}
