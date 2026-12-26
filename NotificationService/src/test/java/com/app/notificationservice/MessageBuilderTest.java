package com.app.notificationservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.notificationservice.dto.MailRequest;
import com.app.notificationservice.service.MessageBuilder;
import org.junit.jupiter.api.Test;

class MessageBuilderTest {

    @Test
    void everyKindOfMailGreetsAndCarriesItsValue() {
        for (var kind : MailRequest.Kind.values()) {
            var message = MessageBuilder.build(new MailRequest(kind, "ana@example.test", "Ana", "value-123"));
            assertThat(message.subject()).isNotBlank();
            assertThat(message.html()).contains("Ana", "value-123");
        }
    }
}
