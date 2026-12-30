package com.app.notificationservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.notificationservice.dto.MailRequest;
import com.app.notificationservice.service.MessageBuilder;
import org.junit.jupiter.api.Test;

class MessageBuilderTest {

    @Test
    void theAccessCodeMailOffersAButton() {
        var message = MessageBuilder.build(new MailRequest(MailRequest.Kind.ACCESS_CODE, "ana@example.test", "Ana",
                "123456", "https://web.test/login#codigo=123456"));
        assertThat(message.html()).contains("href=\"https://web.test/login#codigo=123456\"", "Entrar");
    }

    @Test
    void whatAPersonTypesCannotAddHtml() {
        var message = MessageBuilder.build(new MailRequest(MailRequest.Kind.INVITATION, "ana@example.test",
                "<img src=x>", "https://web.test/activar#abc", null));
        assertThat(message.html()).contains("&lt;img src=x&gt;").doesNotContain("<img src=x>");
    }

    @Test
    void everyKindOfMailGreetsAndCarriesItsValue() {
        for (var kind : MailRequest.Kind.values()) {
            var message = MessageBuilder.build(new MailRequest(kind, "ana@example.test", "Ana", "value-123", null));
            assertThat(message.subject()).isNotBlank();
            assertThat(message.html()).contains("Ana", "value-123");
        }
    }
}
