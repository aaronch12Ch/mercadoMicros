package com.app.notificationservice.service;

public interface MailSender {

    /**
     * @param to destinatario.
     * @param subject asunto.
     * @param html cuerpo.
     */
    void send(String to, String subject, String html);
}
