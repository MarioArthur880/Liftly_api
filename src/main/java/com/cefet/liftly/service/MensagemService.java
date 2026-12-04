package com.cefet.liftly.service;

import com.cefet.liftly.dto.MensagemResponse;
import com.cefet.liftly.model.MensagemGrupo;
import com.cefet.liftly.model.Usuario;
import com.cefet.liftly.repository.GrupoRepository;
import com.cefet.liftly.repository.MensagemGrupoRepository;
import com.cefet.liftly.repository.UsuarioRepository;
import com.cefet.liftly.websocket.ChatSessoes;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class MensagemService {
    private final GrupoRepository grupoRepository;
    private final MensagemGrupoRepository mensagemGrupoRepository;
    private final UsuarioRepository usuarioRepository;
    private final IdempotenciaService idempotenciaService;
    private final ImagemChatService imagemChatService;
    private final ChatSessoes chatSessoes;

    /** @param criada false quando a chave de envio já havia sido processada (reenvio). */
    public record Resultado(MensagemResponse mensagem, boolean criada) { }

    public boolean ehMembro(String grupoId, String usuarioId) {
        return grupoRepository.findById(grupoId)
                .map(grupo -> grupo.getMembrosIds().contains(usuarioId))
                .orElse(false);
    }

    @Transactional
    public Resultado enviar(String grupoId, String usuarioId, String chaveEnvio, String textoBruto, String imagemBruta) {
        if (!ehMembro(grupoId, usuarioId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Você não faz parte deste grupo.");
        }

        String texto = sanitizar(textoBruto);
        String imagem = imagemChatService.validar(imagemBruta);
        if (texto.isBlank() && imagem == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escreva uma mensagem ou envie uma foto.");
        }

        String id = idempotenciaService.reservar("mensagens:" + grupoId, usuarioId, chaveEnvio);
        String nome = usuarioRepository.findById(usuarioId).map(Usuario::getNome).orElse("Usuário");

        var existente = mensagemGrupoRepository.findById(id);
        if (existente.isPresent()) {
            MensagemGrupo m = existente.get();
            return new Resultado(paraResposta(m, nome), false);
        }

        MensagemGrupo mensagem = new MensagemGrupo();
        mensagem.setId(id);
        mensagem.setImagem(imagem);
        mensagem.setGrupoId(grupoId);
        mensagem.setAutorId(usuarioId);
        mensagem.setTexto(texto);
        mensagem.setDataEnvio(Instant.now());
        mensagem = mensagemGrupoRepository.save(mensagem);

        MensagemResponse resposta = paraResposta(mensagem, nome);
        publicarAposCommit(resposta);
        return new Resultado(resposta, true);
    }

    private MensagemResponse paraResposta(MensagemGrupo m, String autorNome) {
        return new MensagemResponse(m.getId(), m.getGrupoId(), m.getAutorId(), autorNome,
                m.getTexto(), m.getImagem(), m.getDataEnvio());
    }

    /** Só avisa os outros participantes depois que a mensagem está gravada no banco. */
    private void publicarAposCommit(MensagemResponse mensagem) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    chatSessoes.publicar(mensagem);
                }
            });
        } else {
            chatSessoes.publicar(mensagem);
        }
    }

    private String sanitizar(String texto) {
        if (texto == null) return "";
        String semControles = texto.replaceAll("[\\p{Cc}&&[^\\n\\t]]", "");
        return semControles.replace("<", "").replace(">", "").trim();
    }
}
