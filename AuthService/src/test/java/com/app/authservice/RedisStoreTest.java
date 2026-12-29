package com.app.authservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.authservice.repository.RedisStore;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Sin Docker se salta en la PC; en CI siempre se ejecuta.
@Testcontainers(disabledWithoutDocker = true)
class RedisStoreTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:8").withExposedPorts(6379);

    @Test
    void countsExpiresAndDeletesOnce() {
        var factory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(redis.getHost(), redis.getMappedPort(6379)));
        factory.afterPropertiesSet();
        factory.start();
        var store = new RedisStore(new StringRedisTemplate(factory));

        assertThat(store.increment("count", Duration.ofMinutes(1))).isEqualTo(1);
        assertThat(store.increment("count", Duration.ofMinutes(1))).isEqualTo(2);
        store.decrement("count");
        assertThat(store.get("count")).hasValue("1");
        assertThat(store.timeToLive("count")).isPositive();
        store.decrement("missing");
        assertThat(store.get("missing")).isEmpty();
        assertThat(store.delete("count")).isTrue();
        assertThat(store.delete("count")).isFalse();
        store.raise("version", 3, Duration.ofMinutes(1));
        store.raise("version", 2, Duration.ofMinutes(1));
        assertThat(store.get("version")).hasValue("3");
        store.raise("version", 4, Duration.ofMinutes(1));
        assertThat(store.get("version")).hasValue("4");
        factory.destroy();
    }
}
