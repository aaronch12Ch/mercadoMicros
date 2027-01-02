package com.app.notificationservice.service;

import com.app.notificationservice.config.MailProperties;
import jakarta.mail.MessagingException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/** Solo para desarrollo: entrega a Mailpit. */
@Component
@ConditionalOnProperty(name = "app.mail-mode", havingValue = "smtp")
public class SmtpMailSender implements MailSender {

    private final JavaMailSender mail;
    private final MailProperties properties;

    SmtpMailSender(JavaMailSender mail, MailProperties properties) {
        this.mail = mail;
        this.properties = properties;
    }

    /**
     * Envía por SMTP (desarrollo).
     * @param to destinatario.
     * @param subject asunto.
     * @param html cuerpo.
     */
    @Override
    public void send(String to, String subject, String html) {
        var message = mail.createMimeMessage();
        try {
            var helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(properties.mailFrom());
            helper.setTo(to);
            helper.setSubject(subject);
            MailContent.fill(helper, html);
        } catch (MessagingException invalid) {
            throw new IllegalStateException("No se pudo armar el correo", invalid);
        }
        mail.send(message);
    }
}
