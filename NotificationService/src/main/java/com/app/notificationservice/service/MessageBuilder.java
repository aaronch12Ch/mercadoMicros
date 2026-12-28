package com.app.notificationservice.service;

import com.app.notificationservice.dto.MailRequest;
import org.springframework.web.util.HtmlUtils;

public final class MessageBuilder {

    private MessageBuilder() {
    }

    public record Message(String subject, String html) {
    }

    public static Message build(MailRequest request) {
        // Lo que escribe una persona se escapa antes de entrar al HTML.
        var name = HtmlUtils.htmlEscape(request.name(), "UTF-8");
        var value = HtmlUtils.htmlEscape(request.value(), "UTF-8");
        return switch (request.kind()) {
            case ACCESS_CODE -> new Message("Tu código de acceso",
                    "<p>Hola, %s.</p><p>Tu código es <strong>%s</strong>. Vence en 10 minutos.</p>"
                            .formatted(name, value) + button(request.link()));
            case CONFIRMATION -> new Message("Confirma tu cuenta",
                    "<p>Hola, %s.</p><p><a href=\"%s\">Confirma tu cuenta</a>. El enlace vence en 48 horas.</p>"
                            .formatted(name, value));
            case INVITATION -> new Message("Te invitaron a appMercado",
                    "<p>Hola, %s.</p><p><a href=\"%s\">Elige tu contraseña</a>. El enlace vence en 48 horas.</p>"
                            .formatted(name, value));
            case RECOVERY -> new Message("Recupera tu contraseña",
                    "<p>Hola, %s.</p><p><a href=\"%s\">Elige una contraseña nueva</a>. Vence en 30 minutos.</p>"
                            .formatted(name, value));
        };
    }

    /** El enlace solo sirve en el navegador donde se escribió la contraseña. */
    private static String button(String link) {
        if (link == null) {
            return "";
        }
        return ("<p><a href=\"%s\" style=\"display:inline-block;background:#1f6b45;color:#ffffff;"
                + "padding:14px 32px;border-radius:999px;text-decoration:none;font-weight:bold\">Entrar</a></p>"
                + "<p>El botón funciona en el mismo equipo y navegador donde escribiste tu contraseña. "
                + "Si no, escribe el código.</p>").formatted(HtmlUtils.htmlEscape(link, "UTF-8"));
    }
}
