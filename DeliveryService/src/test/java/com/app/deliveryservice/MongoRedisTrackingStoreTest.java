package com.app.deliveryservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.deliveryservice.model.Availability;
import com.app.deliveryservice.model.Point;
import com.app.deliveryservice.repository.MongoRedisTrackingStore;
import com.mongodb.client.MongoClients;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

// Sin Docker se salta en la PC; en CI siempre se ejecuta.
@Testcontainers(disabledWithoutDocker = true)
class MongoRedisTrackingStoreTest {

    @Container
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:8").withExposedPorts(6379);

    @Test
    void keepsAvailabilityPositionAndAnExpiringTrail() {
        var connections = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        connections.afterPropertiesSet();
        connections.start();
        try (var client = MongoClients.create(mongo.getConnectionString())) {
            var template = new MongoTemplate(client, "test");
            var store = new MongoRedisTrackingStore(template, new StringRedisTemplate(connections));
            store.setAvailability(40, new Availability(true, 3L));
            assertThat(store.availability(40)).isEqualTo(new Availability(true, 3L));
            assertThat(store.availability(41).available()).isFalse();

            var point = new Point(17.06, -96.72, Instant.parse("2026-01-01T00:00:00Z"));
            store.record(7, 40, point);
            assertThat(store.current(7, 40)).contains(point);
            assertThat(store.current(7, 41)).isEmpty();
            assertThat(template.indexOps("tracking_points").getIndexInfo())
                    .anyMatch(index -> index.getExpireAfter().isPresent());
        } finally {
            connections.destroy();
        }
    }
}
