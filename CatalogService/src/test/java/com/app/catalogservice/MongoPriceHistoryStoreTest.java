package com.app.catalogservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.catalogservice.model.PriceChange;
import com.app.catalogservice.model.Quality;
import com.app.catalogservice.repository.MongoPriceHistoryStore;
import com.mongodb.client.MongoClients;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;

// Sin Docker se salta en la PC; en CI siempre se ejecuta.
@Testcontainers(disabledWithoutDocker = true)
class MongoPriceHistoryStoreTest {

    @Container
    static MongoDBContainer mongo = new MongoDBContainer("mongo:8");

    @Test
    void keepsExactPricesAndOneEntryPerEvent() {
        try (var client = MongoClients.create(mongo.getConnectionString())) {
            var store = new MongoPriceHistoryStore(new MongoTemplate(client, "test"));
            var change = new PriceChange("event", 1, 2, Quality.FIRST, null, new BigDecimal("28.50"), 3,
                    Instant.parse("2026-01-01T00:00:00Z"));
            store.save(change);
            store.save(change);
            assertThat(store.find(1, 2L, 0)).containsExactly(change);
            assertThat(store.find(9, null, 0)).isEmpty();
        }
    }
}
