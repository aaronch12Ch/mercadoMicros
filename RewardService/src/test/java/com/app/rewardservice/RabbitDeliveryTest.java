package com.app.rewardservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.rewardservice.config.MessagingConfig;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;

// Sin Docker se salta en la PC; en CI siempre se ejecuta.
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "MARKET_URL=http://localhost:1")
class RabbitDeliveryTest {

    @Container
    static RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSupport.properties(registry);
        registry.add("RABBITMQ_URL", rabbit::getAmqpUrl);
    }

    @Autowired
    private RabbitTemplate template;
    @Autowired
    private JdbcClient jdbc;

    @Test
    void aPublishedDeliveryBecomesPoints() throws InterruptedException {
        jdbc.sql("INSERT INTO reward_programs (stall_id, pesos_per_point) VALUES (1, 10)").update();
        var body = """
                {"eventId":"%s","type":"DELIVERED","orderId":1,"clientId":30,"stalls":[{"stallId":1,"amount":55}]}"""
                .formatted(UUID.randomUUID());
        template.send(MessagingConfig.exchange, "order.delivered",
                MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8)).build());

        var limit = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        var balance = jdbc.sql("SELECT coalesce(sum(balance), 0) FROM reward_accounts").query(Integer.class);
        while (balance.single() == 0 && System.nanoTime() < limit) {
            Thread.sleep(200);
        }
        assertThat(balance.single()).isEqualTo(5);
    }
}
