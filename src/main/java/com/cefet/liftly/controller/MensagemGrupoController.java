package com.cefet.liftly.controller;

import com.cefet.liftly.config.AuthInterceptor;
import com.cefet.liftly.dto.MensagemRequest;
import com.cefet.liftly.dto.MensagemResponse;
import com.cefet.liftly.model.MensagemGrupo;
import com.cefet.liftly.model.Usuario;
import com.cefet.liftly.repository.MensagemGrupoRepository;
import com.cefet.liftly.repository.UsuarioRepository;
import com.cefet.liftly.service.MensagemService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/grupos/{grupoId}/mensagens")
@RequiredArgsConstructor
public class MensagemGrupoController {
    private final MensagemGrupoRepository mensagemGrupoRepository;
    private final UsuarioRepository usuarioRepository;
    private final MensagemService mensagemService;

    @GetMapping
    public ResponseEntity<List<MensagemResponse>> listar(
            @PathVariable String grupoId,
            @RequestAttribute(AuthInterceptor.USUARIO_ID_ATTR) String usuarioAutenticadoId) {
        if (!mensagemService.ehMembro(grupoId, usuarioAutenticadoId)) return ResponseEntity.status(403).build();

        List<MensagemGrupo> mensagens = new ArrayList<>(mensagemGrupoRepository.findTop100ByGrupoIdOrderByDataEnvioDesc(grupoId));
        Collections.reverse(mensagens);

        Set<String> autores = mensagens.stream().map(MensagemGrupo::getAutorId).collect(Collectors.toSet());
        Map<String, Usuario> usuarios = usuarioRepository.findAllById(autores).stream()
                .collect(Collectors.toMap(Usuario::getId, Function.identity()));

        List<MensagemResponse> resposta = mensagens.stream().map(m -> {
            Usuario autor = usuarios.get(m.getAutorId());
            String nome = autor != null ? autor.getNome() : "Usuário";
            return new MensagemResponse(m.getId(), m.getGrupoId(), m.getAutorId(), nome, m.getTexto(), m.getImagem(), m.getDataEnvio());
        }).toList();
        return ResponseEntity.ok(resposta);
    }

    @PostMapping
    public ResponseEntity<MensagemResponse> enviar(
            @PathVariable String grupoId,
            @RequestAttribute(AuthInterceptor.USUARIO_ID_ATTR) String usuarioAutenticadoId,
            @RequestHeader(value = "Idempotency-Key", required = false) String chaveEnvio,
            @Valid @RequestBody MensagemRequest request) {
        var resultado = mensagemService.enviar(grupoId, usuarioAutenticadoId, chaveEnvio, request.texto(), request.imagem());
        return ResponseEntity.status(resultado.criada() ? 201 : 200).body(resultado.mensagem());
    }
}
