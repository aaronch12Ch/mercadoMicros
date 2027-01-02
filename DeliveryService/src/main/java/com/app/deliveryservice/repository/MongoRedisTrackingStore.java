package com.app.deliveryservice.repository;

import com.app.deliveryservice.model.Availability;
import com.app.deliveryservice.model.Point;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** Posición actual en Redis; disponibilidad y recorrido en MongoDB. */
@Repository
public class MongoRedisTrackingStore implements TrackingStore {

    private static final Logger log = LoggerFactory.getLogger(MongoRedisTrackingStore.class);
    private static final String couriers = "couriers";
    private static final String points = "tracking_points";
    private static final Duration currentLife = Duration.ofMinutes(10);
    private static final Duration historyLife = Duration.ofDays(30);

    private final MongoTemplate mongo;
    private final StringRedisTemplate redis;
    private volatile boolean indexed;

    public MongoRedisTrackingStore(MongoTemplate mongo, StringRedisTemplate redis) {
        this.mongo = mongo;
        this.redis = redis;
    }

    /**
     * @param courierId repartidor.
     * @param availability disponibilidad y zona.
     */
    @Override
    public void setAvailability(long courierId, Availability availability) {
        mongo.save(new Document("_id", courierId)
                .append("available", availability.available())
                .append("zoneId", availability.zoneId()), couriers);
    }

    /**
     * @param courierId repartidor.
     * @return su disponibilidad; no disponible si nunca la marcó.
     */
    @Override
    public Availability availability(long courierId) {
        var found = mongo.findById(courierId, Document.class, couriers);
        return found == null
                ? new Availability(false, null)
                : new Availability(found.getBoolean("available"), found.getLong("zoneId"));
    }

    /**
     * Guarda la posición actual en Redis y el punto del recorrido en MongoDB.
     * @param orderId pedido.
     * @param courierId repartidor.
     * @param point posición.
     */
    @Override
    public void record(long orderId, long courierId, Point point) {
        redis.opsForValue().set(key(orderId, courierId),
                point.latitude() + "," + point.longitude() + "," + point.at(), currentLife);
        try {
            createIndexes();
            mongo.insert(new Document("orderId", orderId)
                    .append("courierId", courierId)
                    .append("latitude", point.latitude())
                    .append("longitude", point.longitude())
                    .append("at", Date.from(point.at())), points);
        } catch (RuntimeException failure) {
            // El cliente ya puede ver la posición; perder un punto del recorrido no debe estorbar.
            log.error("event=tracking_history_failed error={}", failure.getClass().getName());
        }
    }

    /**
     * @param orderId pedido.
     * @param courierId repartidor.
     * @return la última posición, si es reciente.
     */
    @Override
    public Optional<Point> current(long orderId, long courierId) {
        return Optional.ofNullable(redis.opsForValue().get(key(orderId, courierId))).map(value -> {
            var fields = value.split(",");
            return new Point(Double.parseDouble(fields[0]), Double.parseDouble(fields[1]), Instant.parse(fields[2]));
        });
    }

    /**
     * Crea los índices de MongoDB la primera vez.
     * Se crean al primer uso: el servicio arranca aunque MongoDB no responda.
     */
    private void createIndexes() {
        if (!indexed) {
            mongo.indexOps(points).createIndex(new Index().on("at", Sort.Direction.ASC).expire(historyLife));
            mongo.indexOps(points).createIndex(new Index().on("orderId", Sort.Direction.ASC));
            indexed = true;
        }
    }

    /**
     * Con el repartidor en la clave, quien toma un pedido liberado no hereda la posición del anterior.
     * @param orderId pedido.
     * @param courierId repartidor.
     * @return la clave de Redis.
     */
    private static String key(long orderId, long courierId) {
        return "location:order:" + orderId + ":" + courierId;
    }
}
