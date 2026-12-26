package com.app.notificationservice.service;

public interface MailSender {

    void send(String to, String subject, String html);
}
