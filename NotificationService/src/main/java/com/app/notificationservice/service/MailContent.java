package com.app.notificationservice.service;

import jakarta.mail.MessagingException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.MimeMessageHelper;

/** El cuerpo del correo con el logo adjunto: no depende de que la web esté despierta. */
final class MailContent {

    static final String logoId = "logo";

    private MailContent() {
    }

    /**
     * Pone el cuerpo y adjunta el logo.
     * @param helper correo en construcción.
     * @param html cuerpo.
     */
    static void fill(MimeMessageHelper helper, String html) throws MessagingException {
        helper.setText(html, true);
        helper.addInline(logoId, new ClassPathResource("mail/Logo.png"), "image/png");
    }
}
