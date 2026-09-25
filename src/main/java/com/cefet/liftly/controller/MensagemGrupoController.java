package com.cefet.liftly.controller;

import com.cefet.liftly.config.AuthInterceptor;
import com.cefet.liftly.dto.MensagemRequest;
import com.cefet.liftly.dto.MensagemResponse;
import com.cefet.liftly.model.MensagemGrupo;
import com.cefet.liftly.model.Usuario;
import com.cefet.liftly.repository.GrupoRepository;
import com.cefet.liftly.repository.MensagemGrupoRepository;
import com.cefet.liftly.repository.UsuarioRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/grupos/{grupoId}/mensagens")
@RequiredArgsConstructor
public class MensagemGrupoController {
    private final GrupoRepository grupoRepository;
    private final MensagemGrupoRepository mensagemGrupoRepository;
    private final UsuarioRepository usuarioRepository;

    @GetMapping
    public ResponseEntity<List<MensagemResponse>> listar(
            @PathVariable String grupoId,
            @RequestAttribute(AuthInterceptor.USUARIO_ID_ATTR) String usuarioAutenticadoId) {
        if (!ehMembro(grupoId, usuarioAutenticadoId)) return ResponseEntity.status(403).build();

        List<MensagemGrupo> mensagens = new ArrayList<>(mensagemGrupoRepository.findTop100ByGrupoIdOrderByDataEnvioDesc(grupoId));
        Collections.reverse(mensagens);

        Set<String> autores = mensagens.stream().map(MensagemGrupo::getAutorId).collect(Collectors.toSet());
        Map<String, Usuario> usuarios = usuarioRepository.findAllById(autores).stream()
                .collect(Collectors.toMap(Usuario::getId, Function.identity()));

        List<MensagemResponse> resposta = mensagens.stream().map(m -> {
            Usuario autor = usuarios.get(m.getAutorId());
            String nome = autor != null ? autor.getNome() : "Usuário";
            return new MensagemResponse(m.getId(), m.getGrupoId(), m.getAutorId(), nome, m.getTexto(), m.getDataEnvio());
        }).toList();
        return ResponseEntity.ok(resposta);
    }

    @PostMapping
    public ResponseEntity<MensagemResponse> enviar(
            @PathVariable String grupoId,
            @RequestAttribute(AuthInterceptor.USUARIO_ID_ATTR) String usuarioAutenticadoId,
            @Valid @RequestBody MensagemRequest request) {
        if (!ehMembro(grupoId, usuarioAutenticadoId)) return ResponseEntity.status(403).build();

        String texto = sanitizar(request.texto());
        if (texto.isBlank()) return ResponseEntity.badRequest().build();

        MensagemGrupo mensagem = new MensagemGrupo();
        mensagem.setId(UUID.randomUUID().toString());
        mensagem.setGrupoId(grupoId);
        mensagem.setAutorId(usuarioAutenticadoId);
        mensagem.setTexto(texto);
        mensagem.setDataEnvio(Instant.now());
        mensagem = mensagemGrupoRepository.save(mensagem);

        String nome = usuarioRepository.findById(usuarioAutenticadoId).map(Usuario::getNome).orElse("Usuário");
        return ResponseEntity.status(201).body(new MensagemResponse(
                mensagem.getId(), grupoId, usuarioAutenticadoId, nome, mensagem.getTexto(), mensagem.getDataEnvio()
        ));
    }

    private boolean ehMembro(String grupoId, String usuarioId) {
        return grupoRepository.findById(grupoId)
                .map(grupo -> grupo.getMembrosIds().contains(usuarioId))
                .orElse(false);
    }

    private String sanitizar(String texto) {
        if (texto == null) return "";
        String semControles = texto.replaceAll("[\\p{Cc}&&[^\\n\\t]]", "");
        return semControles.replace("<", "").replace(">", "").trim();
    }
}
