package com.cefet.liftly.service;

import com.cefet.liftly.dto.MensagemResponse;
import com.cefet.liftly.model.Grupo;
import com.cefet.liftly.model.MensagemGrupo;
import com.cefet.liftly.repository.GrupoRepository;
import com.cefet.liftly.repository.MensagemGrupoRepository;
import com.cefet.liftly.repository.UsuarioRepository;
import com.cefet.liftly.websocket.ChatSessoes;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class MensagemServiceTests {
    private final GrupoRepository grupos = mock(GrupoRepository.class);
    private final MensagemGrupoRepository mensagens = mock(MensagemGrupoRepository.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final IdempotenciaService chaves = mock(IdempotenciaService.class);
    private final ImagemChatService imagens = mock(ImagemChatService.class);
    private final ChatSessoes sessoes = mock(ChatSessoes.class);
    private final MensagemService servico = new MensagemService(grupos, mensagens, usuarios, chaves, imagens, sessoes);

    private void membro() {
        Grupo grupo = new Grupo();
        grupo.setMembrosIds(new ArrayList<>(List.of("u")));
        when(grupos.findById("g")).thenReturn(Optional.of(grupo));
        when(usuarios.findById("u")).thenReturn(Optional.empty());
    }

    @Test void reenvioRetornaRegistroExistenteSemSalvarNemPublicar() {
        membro();
        MensagemGrupo m = new MensagemGrupo();
        m.setId("m"); m.setGrupoId("g"); m.setAutorId("u"); m.setTexto("Olá"); m.setDataEnvio(Instant.now());
        when(chaves.reservar("mensagens:g", "u", "chave-000000000000")).thenReturn("m");
        when(mensagens.findById("m")).thenReturn(Optional.of(m));

        var r = servico.enviar("g", "u", "chave-000000000000", "Olá", null);

        assertFalse(r.criada());
        assertEquals("m", r.mensagem().id());
        verify(mensagens, never()).save(any());
        verify(sessoes, never()).publicar(any());
    }

    @Test void mensagemNovaESalvaEPublicadaParaOGrupo() {
        membro();
        when(chaves.reservar(anyString(), anyString(), any())).thenReturn("m");
        when(mensagens.findById("m")).thenReturn(Optional.empty());
        when(mensagens.save(any())).thenAnswer(i -> i.getArgument(0));

        var r = servico.enviar("g", "u", null, "  Bora treinar  ", null);

        assertTrue(r.criada());
        assertEquals("Bora treinar", r.mensagem().texto());
        verify(sessoes).publicar(any(MensagemResponse.class));
    }

    @Test void aceitaFotoSemLegenda() {
        membro();
        when(imagens.validar("foto")).thenReturn("foto");
        when(chaves.reservar(anyString(), anyString(), any())).thenReturn("m");
        when(mensagens.findById("m")).thenReturn(Optional.empty());
        when(mensagens.save(any())).thenAnswer(i -> i.getArgument(0));

        var r = servico.enviar("g", "u", null, "", "foto");

        assertTrue(r.criada());
        assertEquals("foto", r.mensagem().imagem());
    }

    @Test void impedeNaoMembroEMensagemVazia() {
        when(grupos.findById("g")).thenReturn(Optional.empty());
        var proibido = assertThrows(ResponseStatusException.class, () -> servico.enviar("g", "u", null, "Olá", null));
        assertEquals(403, proibido.getStatusCode().value());

        membro();
        var vazio = assertThrows(ResponseStatusException.class, () -> servico.enviar("g", "u", null, " ", null));
        assertEquals(400, vazio.getStatusCode().value());
        verify(mensagens, never()).save(any());
        verify(sessoes, never()).publicar(any());
    }
}
