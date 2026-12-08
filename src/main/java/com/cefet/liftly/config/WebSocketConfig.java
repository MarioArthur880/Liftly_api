package com.cefet.liftly.config;

import com.cefet.liftly.websocket.ChatWebSocketHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {

    private static final String LIMITE_MENSAGEM = String.valueOf(1024 * 1024);

    private final ChatWebSocketHandler chatWebSocketHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(chatWebSocketHandler, "/ws/chat")
                .setAllowedOrigins(
                        "http://localhost:8100",
                        "http://localhost:4200",
                        "https://liftly-ionic.onrender.com",
                        "http://localhost",
                        "https://localhost",
                        "capacitor://localhost"
                );
    }

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> limiteDeMensagemWebSocket() {
        return factory -> factory.addContextCustomizers(context -> {
            context.addParameter("org.apache.tomcat.websocket.textBufferSize", LIMITE_MENSAGEM);
            context.addParameter("org.apache.tomcat.websocket.binaryBufferSize", LIMITE_MENSAGEM);
        });
    }
}
