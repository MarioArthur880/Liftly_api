package com.cefet.liftly.controller;

import com.cefet.liftly.dto.MensagemRequest;
import com.cefet.liftly.dto.MensagemResponse;
import com.cefet.liftly.repository.MensagemGrupoRepository;
import com.cefet.liftly.repository.UsuarioRepository;
import com.cefet.liftly.service.MensagemService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MensagemGrupoControllerTests {
    private final MensagemGrupoRepository mensagens = mock(MensagemGrupoRepository.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final MensagemService servico = mock(MensagemService.class);
    private final MensagemGrupoController controller = new MensagemGrupoController(mensagens, usuarios, servico);

    private MensagemResponse resposta() {
        return new MensagemResponse("m", "g", "u", "Ana", "Olá", null, Instant.now());
    }

    @Test void mensagemNovaRetorna201() {
        when(servico.enviar("g", "u", "chave-000000000000", "Olá", null))
                .thenReturn(new MensagemService.Resultado(resposta(), true));
        var r = controller.enviar("g", "u", "chave-000000000000", new MensagemRequest("Olá", null));
        assertEquals(201, r.getStatusCode().value());
        assertEquals("m", r.getBody().id());
    }

    @Test void reenvioRetorna200ComORegistroExistente() {
        when(servico.enviar("g", "u", "chave-000000000000", "Olá", null))
                .thenReturn(new MensagemService.Resultado(resposta(), false));
        var r = controller.enviar("g", "u", "chave-000000000000", new MensagemRequest("Olá", null));
        assertEquals(200, r.getStatusCode().value());
        assertEquals("m", r.getBody().id());
    }

    @Test void naoMembroNaoListaMensagens() {
        when(servico.ehMembro("g", "u")).thenReturn(false);
        assertEquals(403, controller.listar("g", "u").getStatusCode().value());
        verifyNoInteractions(mensagens);
    }

    @Test void erroDoServicoSobe() {
        when(servico.enviar(any(), any(), any(), any(), any()))
                .thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN));
        assertThrows(ResponseStatusException.class,
                () -> controller.enviar("g", "u", null, new MensagemRequest("Olá", null)));
    }
}
