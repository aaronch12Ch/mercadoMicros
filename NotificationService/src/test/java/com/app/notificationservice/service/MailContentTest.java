package com.app.notificationservice.service;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.MimeMessageHelper;

class MailContentTest {

    @Test
    void theLogoTravelsWithTheMail() throws Exception {
        var message = new MimeMessage(Session.getInstance(new Properties()));
        MailContent.fill(new MimeMessageHelper(message, true, "UTF-8"), "<img src=\"cid:logo\">");
        message.saveChanges();
        var bytes = new ByteArrayOutputStream();
        message.writeTo(bytes);

        assertThat(bytes.toString()).contains("Content-ID: <logo>", "image/png", "cid:logo");
    }
}
