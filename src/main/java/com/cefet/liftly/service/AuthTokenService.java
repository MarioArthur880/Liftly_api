package com.cefet.liftly.service;

import com.cefet.liftly.model.AuthToken;
import com.cefet.liftly.repository.AuthTokenRepository;
import com.cefet.liftly.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthTokenService {
    private final AuthTokenRepository authTokenRepository;
    private final UsuarioRepository usuarioRepository;

    public String criar(String usuarioId) {
        AuthToken authToken = new AuthToken();
        authToken.setToken(UUID.randomUUID() + "." + UUID.randomUUID());
        authToken.setUsuarioId(usuarioId);
        authToken.setExpiraEm(Instant.now().plus(7, ChronoUnit.DAYS));
        authTokenRepository.save(authToken);
        return authToken.getToken();
    }

    public Optional<String> validar(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        return authTokenRepository.findById(token)
                .filter(t -> t.getExpiraEm().isAfter(Instant.now()))
                .filter(t -> usuarioRepository.findById(t.getUsuarioId())
                        .map(u -> !Boolean.FALSE.equals(u.getAtivo()))
                        .orElse(false))
                .map(AuthToken::getUsuarioId);
    }

    public void revogar(String token) {
        if (token != null && !token.isBlank()) authTokenRepository.deleteById(token);
    }

    @Transactional
    public void revogarTodos(String usuarioId) {
        authTokenRepository.deleteByUsuarioId(usuarioId);
    }
}
