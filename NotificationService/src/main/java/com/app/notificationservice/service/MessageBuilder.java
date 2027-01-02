package com.app.notificationservice.service;

import com.app.notificationservice.dto.MailRequest;
import org.springframework.web.util.HtmlUtils;

public final class MessageBuilder {

    private MessageBuilder() {
    }

    public record Message(String subject, String html) {
    }

    /**
     * @param request tipo de correo y datos.
     * @return el asunto y el cuerpo.
     */
    public static Message build(MailRequest request) {
        // Lo que escribe una persona se escapa antes de entrar al HTML.
        var name = escape(request.name());
        var value = escape(request.value());
        return switch (request.kind()) {
            case ACCESS_CODE -> message("Tu código de acceso", "Tu código de acceso", name,
                    paragraph("Escríbelo para entrar a tu cuenta:") + code(value)
                            + note("Vence en 10 minutos. No lo compartas: nadie de Mercapuerta te lo va a pedir.")
                            + enter(request.link()));
            case CONFIRMATION -> message("Confirma tu cuenta", "Confirma tu cuenta", name,
                    paragraph("Falta un paso para empezar a comprar en tu mercado.")
                            + button(value, "Confirmar mi cuenta") + note("El enlace vence en 48 horas."));
            case INVITATION -> message("Te invitaron a Mercapuerta", "Ya puedes ser parte de Mercapuerta", name,
                    paragraph("Te invitamos a la app que acerca los locales del mercado a la puerta de cada cliente. "
                            + "Elige tu contraseña para activar tu cuenta.")
                            + button(value, "Activar mi cuenta") + note("El enlace vence en 48 horas."));
            case RECOVERY -> message("Recupera tu contraseña", "Recupera tu contraseña", name,
                    paragraph("Recibimos tu solicitud para cambiarla.") + button(value, "Elegir contraseña nueva")
                            + note("El enlace vence en 30 minutos."));
        };
    }

    /**
     * El enlace solo sirve en el navegador donde se escribió la contraseña.
     * @param link enlace para entrar, o null.
     * @return el botón «Entrar» y su nota, o vacío.
     */
    private static String enter(String link) {
        if (link == null) {
            return "";
        }
        return button(escape(link), "Entrar")
                + note("El botón funciona en el mismo equipo y navegador donde escribiste tu contraseña. "
                        + "Si no, escribe el código.");
    }

    /**
     * @param text texto de una persona.
     * @return el texto seguro para HTML.
     */
    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text, "UTF-8");
    }

    /**
     * @param text texto.
     * @return un párrafo con estilo.
     */
    private static String paragraph(String text) {
        return "<p style=\"margin:0 0 16px;font-size:16px;line-height:1.5\">" + text + "</p>";
    }

    /**
     * @param text texto.
     * @return una nota pequeña.
     */
    private static String note(String text) {
        return "<p style=\"margin:16px 0 0;font-size:13px;line-height:1.5;color:#5b645e\">" + text + "</p>";
    }

    /**
     * @param value código.
     * @return el recuadro grande con el código.
     */
    private static String code(String value) {
        return "<p style=\"margin:0;padding:16px;background:#fbf7ef;border:2px dashed #f2b705;border-radius:12px;"
                + "text-align:center;font-size:34px;font-weight:bold;letter-spacing:8px;color:#123f29\">" + value + "</p>";
    }

    /**
     * @param link destino.
     * @param label texto.
     * @return un botón.
     */
    private static String button(String link, String label) {
        return "<p style=\"margin:24px 0 0;text-align:center\"><a href=\"" + link
                + "\" style=\"display:inline-block;background:#1f6b45;color:#ffffff;padding:14px 32px;"
                + "border-radius:999px;text-decoration:none;font-weight:bold;font-size:16px\">" + label + "</a></p>";
    }

    /**
     * Tablas y estilos en cada etiqueta: es lo que respetan los programas de correo. El logo viaja adjunto.
     * @param subject asunto.
     * @param title título.
     * @param name nombre del destinatario.
     * @param body contenido.
     * @return el correo completo con la plantilla.
     */
    private static Message message(String subject, String title, String name, String body) {
        return new Message(subject, """
                <!doctype html>
                <html lang="es"><body style="margin:0;padding:0;background:#fbf7ef">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#fbf7ef">
                <tr><td align="center" style="padding:24px 12px">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:480px;\
                background:#ffffff;border-radius:16px;overflow:hidden;font-family:Arial,Helvetica,sans-serif;color:#1e2420">
                <tr><td align="center" style="background:#123f29;padding:28px 24px">
                <img src="cid:%s" width="72" height="72" alt="" style="display:block;border:2px solid #f2b705;\
                border-radius:18px">
                <p style="margin:12px 0 0;font-family:Georgia,serif;font-size:26px;font-weight:bold;color:#ffffff">\
                Mercapuerta</p>
                <p style="margin:4px 0 0;font-size:13px;color:#f2b705">Del mercado a tu puerta</p>
                </td></tr>
                <tr><td style="padding:28px 24px">
                <h1 style="margin:0 0 16px;font-family:Georgia,serif;font-size:22px;color:#123f29">%s</h1>
                <p style="margin:0 0 16px;font-size:16px">Hola, %s.</p>
                %s
                </td></tr>
                <tr><td style="padding:16px 24px;border-top:1px solid #e8e0d0;font-size:12px;color:#5b645e;text-align:center">
                Si no esperabas este correo, puedes ignorarlo.
                </td></tr>
                </table>
                </td></tr>
                </table>
                </body></html>
                """.formatted(MailContent.logoId, title, name, body));
    }
}
