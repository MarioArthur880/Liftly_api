package com.cefet.liftly.websocket;

import com.cefet.liftly.dto.MensagemResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ChatSessoes {
    private static final Logger log = LoggerFactory.getLogger(ChatSessoes.class);

    private static final int LIMITE_TEMPO_ENVIO = 10_000;
    private static final int LIMITE_BUFFER_ENVIO = 4 * 1024 * 1024;

    public static final class Conexao {
        private final WebSocketSession sessao;
        private volatile String usuarioId;
        private final Set<String> grupos = ConcurrentHashMap.newKeySet();

        Conexao(WebSocketSession original) {
            this.sessao = new ConcurrentWebSocketSessionDecorator(original, LIMITE_TEMPO_ENVIO, LIMITE_BUFFER_ENVIO);
        }

        public String getUsuarioId() { return usuarioId; }
        public boolean autenticada() { return usuarioId != null; }
        public void autenticar(String usuarioId) { this.usuarioId = usuarioId; }
    }

    private final ObjectMapper objectMapper;
    private final Map<String, Conexao> conexoes = new ConcurrentHashMap<>();
    private final Map<String, Set<Conexao>> porGrupo = new ConcurrentHashMap<>();

    public ChatSessoes(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Conexao registrar(WebSocketSession sessao) {
        Conexao conexao = new Conexao(sessao);
        conexoes.put(sessao.getId(), conexao);
        return conexao;
    }

    public Conexao obter(WebSocketSession sessao) {
        return conexoes.get(sessao.getId());
    }

    public void inscrever(Conexao conexao, String grupoId) {
        conexao.grupos.add(grupoId);
        porGrupo.computeIfAbsent(grupoId, k -> ConcurrentHashMap.newKeySet()).add(conexao);
    }

    public void sair(Conexao conexao, String grupoId) {
        conexao.grupos.remove(grupoId);
        Set<Conexao> inscritos = porGrupo.get(grupoId);
        if (inscritos != null) {
            inscritos.remove(conexao);
            if (inscritos.isEmpty()) porGrupo.remove(grupoId, inscritos);
        }
    }

    public void remover(WebSocketSession sessao) {
        Conexao conexao = conexoes.remove(sessao.getId());
        if (conexao == null) return;
        for (String grupoId : Set.copyOf(conexao.grupos)) sair(conexao, grupoId);
    }

    public void publicar(MensagemResponse mensagem) {
        Set<Conexao> inscritos = porGrupo.get(mensagem.grupoId());
        if (inscritos == null || inscritos.isEmpty()) return;
        TextMessage texto = serializar(Map.of("type", "message", "mensagem", mensagem));
        if (texto == null) return;
        for (Conexao conexao : inscritos) enviarTexto(conexao, texto);
    }

    public void enviar(Conexao conexao, Map<String, ?> payload) {
        TextMessage texto = serializar(payload);
        if (texto != null) enviarTexto(conexao, texto);
    }

    public void fechar(Conexao conexao, CloseStatus status) {
        try {
            conexao.sessao.close(status);
        } catch (Exception e) {
            log.debug("Falha ao fechar conexão do chat", e);
        }
    }

    private TextMessage serializar(Object payload) {
        try {
            return new TextMessage(objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.error("Falha ao serializar mensagem do chat", e);
            return null;
        }
    }

    private void enviarTexto(Conexao conexao, TextMessage texto) {
        try {
            if (conexao.sessao.isOpen()) conexao.sessao.sendMessage(texto);
        } catch (Exception e) {

            log.debug("Falha ao enviar para uma conexão do chat; encerrando", e);
            fechar(conexao, CloseStatus.SESSION_NOT_RELIABLE);
        }
    }
}
