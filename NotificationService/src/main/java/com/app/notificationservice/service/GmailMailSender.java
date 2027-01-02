package com.app.notificationservice.service;

import com.app.notificationservice.config.MailProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** API de Gmail: funciona donde los puertos SMTP están bloqueados. */
@Component
@ConditionalOnProperty(name = "app.mail-mode", havingValue = "gmail")
public class GmailMailSender implements MailSender {

    private final MailProperties properties;
    private final RestClient client;

    GmailMailSender(MailProperties properties) {
        if (isBlank(properties.gmailClientId()) || isBlank(properties.gmailClientSecret())
                || isBlank(properties.gmailRefreshToken())) {
            throw new IllegalStateException(
                    "Faltan GMAIL_CLIENT_ID, GMAIL_CLIENT_SECRET o GMAIL_REFRESH_TOKEN");
        }
        this.properties = properties;
        // Holgado: con poca CPU, la primera conexión TLS tarda varios segundos.
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(30));
        client = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * Envía por la API de Gmail.
     * @param to destinatario.
     * @param subject asunto.
     * @param html cuerpo.
     */
    @Override
    public void send(String to, String subject, String html) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("client_id", properties.gmailClientId());
        form.add("client_secret", properties.gmailClientSecret());
        form.add("refresh_token", properties.gmailRefreshToken());
        form.add("grant_type", "refresh_token");
        Map<?, ?> token = client.post().uri("https://oauth2.googleapis.com/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(Map.class);
        var raw = encode(to, subject, html);
        try {
            client.post().uri("https://gmail.googleapis.com/gmail/v1/users/me/messages/send")
                    .headers(headers -> headers.setBearerAuth(String.valueOf(token.get("access_token"))))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("raw", raw))
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.BadRequest rejected) {
            // Al enviar, un 400 es por el mensaje (casi siempre la dirección), no porque Gmail esté fallando.
            throw new RejectedRecipientException(rejected);
        }
    }

    /**
     * @param to destinatario.
     * @param subject asunto.
     * @param html cuerpo.
     * @return el mensaje en el formato que pide Gmail.
     */
    private String encode(String to, String subject, String html) {
        try {
            var message = new MimeMessage(Session.getInstance(new Properties()));
            var helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(properties.mailFrom());
            try {
                helper.setTo(to);
            } catch (MessagingException invalid) {
                throw new RejectedRecipientException(invalid);
            }
            helper.setSubject(subject);
            MailContent.fill(helper, html);
            message.saveChanges();
            var bytes = new ByteArrayOutputStream();
            message.writeTo(bytes);
            return Base64.getUrlEncoder().encodeToString(bytes.toByteArray());
        } catch (MessagingException | IOException invalid) {
            throw new IllegalStateException("No se pudo armar el correo", invalid);
        }
    }

    /**
     * @param value texto.
     * @return true si es null o está vacío.
     */
    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
