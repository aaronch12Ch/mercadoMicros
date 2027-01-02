package com.app.deliveryservice.service;

import com.app.deliveryservice.dto.Requests;
import com.app.deliveryservice.dto.Responses;
import com.app.deliveryservice.exception.ApiException;
import com.app.deliveryservice.model.Availability;
import com.app.deliveryservice.model.Point;
import com.app.deliveryservice.repository.TrackingStore;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class DeliveryService {

    private final Orders orders;
    private final Markets markets;
    private final TrackingStore tracking;

    DeliveryService(Orders orders, Markets markets, TrackingStore tracking) {
        this.orders = orders;
        this.markets = markets;
        this.tracking = tracking;
    }

    /**
     * @param courierId repartidor.
     * @return su disponibilidad.
     */
    public Availability availability(long courierId) {
        return tracking.availability(courierId);
    }

    /**
     * @param courierId repartidor.
     * @param request disponibilidad y zona.
     * @return lo guardado.
     */
    public Availability setAvailability(long courierId, Requests.Availability request) {
        if (request.available()) {
            if (request.zoneId() == null || markets.inZone(request.zoneId()).isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Elige una zona.");
            }
        }
        var availability = new Availability(request.available(), request.zoneId());
        tracking.setAvailability(courierId, availability);
        return availability;
    }

    /**
     * @param courierId repartidor.
     * @return pedidos listos de su zona.
     */
    public List<Responses.Available> available(long courierId) {
        var zone = zoneMarkets(courierId);
        return orders.available(List.copyOf(zone.keySet())).stream()
                .map(order -> {
                    var market = zone.get(order.marketId());
                    return new Responses.Available(order.orderId(), market.name(), market.address(),
                            order.stallCount(), order.deliveryFee());
                })
                .toList();
    }

    /**
     * @param courierId repartidor.
     * @param orderId pedido.
     * @return la entrega.
     */
    public Responses.Current take(long courierId, long orderId) {
        return describe(orders.take(orderId, courierId, List.copyOf(zoneMarkets(courierId).keySet())));
    }

    /**
     * @param courierId repartidor.
     * @return su entrega en curso.
     */
    public Responses.Current current(long courierId) {
        return describe(orders.current(courierId).orElseThrow(DeliveryService::missing));
    }

    /**
     * @param courierId repartidor.
     * @param orderId pedido.
     */
    public void release(long courierId, long orderId) {
        orders.release(orderId, courierId);
    }

    /**
     * @param courierId repartidor.
     * @param orderId pedido.
     * @return la entrega.
     */
    public Responses.Current pickUp(long courierId, long orderId) {
        return describe(orders.pickUp(orderId, courierId));
    }

    /**
     * @param courierId repartidor.
     * @param orderId pedido.
     * @param code código del cliente.
     * @return la entrega terminada.
     */
    public Responses.Current complete(long courierId, long orderId, String code) {
        return describe(orders.complete(orderId, courierId, code));
    }

    /**
     * @param courierId repartidor.
     * @param orderId pedido.
     * @param location coordenadas nuevas.
     */
    public void move(long courierId, long orderId, Requests.Location location) {
        var order = orders.tracking(orderId);
        if (!Long.valueOf(courierId).equals(order.courierId())) {
            throw missing();
        }
        if (!active(order)) {
            throw new ApiException(HttpStatus.CONFLICT, "Ese pedido ya terminó.");
        }
        tracking.record(orderId, courierId, new Point(location.latitude(), location.longitude(), Instant.now()));
    }

    /**
     * Solo el cliente del pedido y el administrador, y solo mientras está en curso.
     * @param userId quién pregunta.
     * @param administrator si es administrador.
     * @param orderId pedido.
     * @return la posición del repartidor.
     */
    public Point locate(long userId, boolean administrator, long orderId) {
        var order = orders.tracking(orderId);
        if (!administrator && order.clientId() != userId || order.courierId() == null || !active(order)) {
            throw missing();
        }
        return tracking.current(orderId, order.courierId()).orElseThrow(DeliveryService::missing);
    }

    /**
     * @param courierId repartidor disponible.
     * @return los mercados de su zona, por id.
     */
    private Map<Long, Markets.Market> zoneMarkets(long courierId) {
        var availability = tracking.availability(courierId);
        if (!availability.available()) {
            throw new ApiException(HttpStatus.CONFLICT, "Márcate como disponible primero.");
        }
        return markets.inZone(availability.zoneId()).orElse(List.of()).stream()
                .collect(Collectors.toMap(Markets.Market::id, Function.identity()));
    }

    /**
     * @param delivery entrega de OrderService.
     * @return la misma con nombres de mercado y locales.
     */
    private Responses.Current describe(Orders.Delivery delivery) {
        var market = markets.find(delivery.marketId());
        var spots = market.map(Markets.Market::stalls).orElse(List.of()).stream()
                .collect(Collectors.toMap(Markets.Spot::id, Function.identity()));
        var stops = delivery.stops().stream().map(stop -> {
            var spot = spots.get(stop.stallId());
            var items = stop.items().stream()
                    .map(item -> new Responses.Item(item.productName(), item.quality(), item.unit(),
                            item.unitPrice(), item.quantity()))
                    .toList();
            return new Responses.Stop(stop.stallId(), spot == null ? "" : spot.name(),
                    spot == null ? "" : spot.number(), stop.amount(), items);
        }).toList();
        return new Responses.Current(delivery.orderId(), delivery.status(),
                market.map(Markets.Market::name).orElse(""), market.map(Markets.Market::address).orElse(""),
                delivery.address(), delivery.deliveryFee(), delivery.total(), stops, delivery.latitude(),
                delivery.longitude(), Boolean.TRUE.equals(delivery.prepaid()));
    }

    /**
     * @param order seguimiento.
     * @return true si el pedido sigue en curso.
     */
    private static boolean active(Orders.Tracking order) {
        return "READY".equals(order.status()) || "PICKED_UP".equals(order.status());
    }

    /** @return error 404. */
    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "No existe.");
    }
}
