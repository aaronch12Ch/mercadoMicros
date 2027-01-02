package com.app.catalogservice.repository;

import com.app.catalogservice.model.PriceChange;
import com.app.catalogservice.model.Quality;
import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

@Component
public class MongoPriceHistoryStore implements PriceHistoryStore {

    private static final String collection = "price_history";
    private static final int pageSize = 30;

    private final MongoTemplate mongo;

    public MongoPriceHistoryStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /**
     * Guarda un cambio de precio en MongoDB.
     * @param change cambio.
     */
    @Override
    public void save(PriceChange change) {
        var document = new Document("_id", change.eventId())
                .append("stallId", change.stallId())
                .append("productId", change.productId())
                .append("quality", change.quality().name())
                .append("oldPrice", decimal(change.oldPrice()))
                .append("newPrice", decimal(change.newPrice()))
                .append("authorId", change.authorId())
                .append("occurredAt", Date.from(change.occurredAt()));
        mongo.save(document, collection);
    }

    /**
     * @param stallId local.
     * @param productId producto, o null.
     * @param page número de página.
     * @return cambios del más nuevo al más viejo.
     */
    @Override
    public List<PriceChange> find(long stallId, Long productId, int page) {
        var criteria = Criteria.where("stallId").is(stallId);
        if (productId != null) {
            criteria.and("productId").is(productId);
        }
        var query = new Query(criteria).with(Sort.by(Sort.Direction.DESC, "occurredAt"))
                .skip((long) Math.max(0, page) * pageSize).limit(pageSize);
        return mongo.find(query, Document.class, collection).stream()
                .map(found -> new PriceChange(found.getString("_id"), found.getLong("stallId"),
                        found.getLong("productId"), Quality.valueOf(found.getString("quality")),
                        number(found.get("oldPrice", Decimal128.class)),
                        number(found.get("newPrice", Decimal128.class)), found.getLong("authorId"),
                        found.getDate("occurredAt").toInstant()))
                .toList();
    }

    /**
     * @param value número, o null.
     * @return en el formato de MongoDB.
     */
    private static Decimal128 decimal(BigDecimal value) {
        return value == null ? null : new Decimal128(value);
    }

    /**
     * @param value número de MongoDB, o null.
     * @return como BigDecimal.
     */
    private static BigDecimal number(Decimal128 value) {
        return value == null ? null : value.bigDecimalValue();
    }
}
