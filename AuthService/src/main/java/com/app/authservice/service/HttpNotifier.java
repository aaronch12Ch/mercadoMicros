package com.app.authservice.service;

import com.app.authservice.config.AppProperties;
import com.app.authservice.exception.ApiException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpNotifier implements Notifier {

    private final RestClient client;
    private final String webUrl;

    HttpNotifier(AppProperties properties) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        // El servicio de correo puede estar dormido y tardar más de un minuto en despertar.
        factory.setReadTimeout(Duration.ofSeconds(90));
        client = RestClient.builder().requestFactory(factory)
                .baseUrl(properties.notificationUrl())
                .requestInterceptor(new Breaker())
                .defaultHeader("X-Service-Secret", properties.serviceSecret())
                .build();
        webUrl = properties.webUrl();
    }

    /**
     * Pide al servicio de correo que envíe un mensaje.
     * Sin reintentos: repetir podría mandar dos correos.
     * @param kind tipo de correo.
     * @param email destinatario.
     * @param name nombre.
     * @param value código o enlace.
     */
    @Override
    public void send(Kind kind, String email, String name, String value) {
        var mail = new HashMap<>(Map.of("kind", kind.name(), "to", email, "name", name, "value", value));
        if (kind == Kind.ACCESS_CODE) {
            // Después de # para que el código no quede en registros de ningún servidor.
            mail.put("link", webUrl + "/login#codigo=" + value);
        }
        try {
            client.post().uri("/internal/mail")
                    .body(mail)
                    .retrieve().toBodilessEntity();
        } catch (RestClientException failure) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No pudimos enviar el correo. Intenta más tarde.");
        }
    }
}
