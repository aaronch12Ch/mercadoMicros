package com.app.orderservice.service;

import com.app.orderservice.dto.CourierViews;
import com.app.orderservice.event.OrderEvent;
import com.app.orderservice.exception.ApiException;
import com.app.orderservice.model.Assignment;
import com.app.orderservice.model.Item;
import com.app.orderservice.model.Order;
import com.app.orderservice.model.OrderStatus;
import com.app.orderservice.model.PaymentMethod;
import com.app.orderservice.model.PartStatus;
import com.app.orderservice.repository.CourierRepository;
import com.app.orderservice.repository.OrderRepository;
import com.app.orderservice.repository.OutboxRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CourierService {

    private static final Logger log = LoggerFactory.getLogger(CourierService.class);
    private static final int maxCodeAttempts = 5;
    private static final Duration codeBlock = Duration.ofMinutes(15);

    private final CourierRepository couriers;
    private final OrderRepository orders;
    private final TransactionTemplate transaction;
    private final OutboxRepository outbox;

    CourierService(CourierRepository couriers, OrderRepository orders, TransactionTemplate transaction,
            OutboxRepository outbox) {
        this.outbox = outbox;
        this.couriers = couriers;
        this.orders = orders;
        this.transaction = transaction;
    }

    /**
     * @param marketIds mercados.
     * @return pedidos disponibles.
     */
    public List<CourierViews.Available> available(List<Long> marketIds) {
        return couriers.available(marketIds);
    }

    /**
     * @param courierId repartidor.
     * @return su entrega en curso.
     */
    public CourierViews.Delivery current(long courierId) {
        return view(couriers.activeOrder(courierId).orElseThrow(CourierService::missing));
    }

    /**
     * @param orderId pedido.
     * @param courierId repartidor.
     * @param marketIds mercados donde trabaja.
     * @return la entrega.
     */
    public CourierViews.Delivery take(long orderId, long courierId, List<Long> marketIds) {
        try {
            transaction.executeWithoutResult(status -> {
                var order = couriers.lock(orderId)
                        .filter(found -> marketIds.contains(found.marketId()))
                        .orElseThrow(CourierService::missing);
                if (Long.valueOf(courierId).equals(order.courierId()) && order.status() == OrderStatus.READY) {
                    return;
                }
                if (order.status() != OrderStatus.READY || order.courierId() != null) {
                    throw conflict("Ese pedido ya no está disponible.");
                }
                couriers.assign(orderId, courierId);
            });
        } catch (DuplicateKeyException busy) {
            throw conflict("Ya tienes un pedido en curso.");
        }
        log.info("event=order_taken orderId={} courierId={}", orderId, courierId);
        return view(orderId);
    }

    /**
     * @param orderId pedido que se suelta.
     * @param courierId repartidor.
     */
    public void release(long orderId, long courierId) {
        transaction.executeWithoutResult(status -> {
            own(orderId, courierId, OrderStatus.READY);
            couriers.assign(orderId, null);
        });
        log.info("event=order_released orderId={} courierId={}", orderId, courierId);
    }

    /**
     * @param orderId pedido.
     * @param courierId repartidor.
     * @return la entrega como recogida.
     */
    public CourierViews.Delivery pickUp(long orderId, long courierId) {
        transaction.executeWithoutResult(status -> {
            own(orderId, courierId, OrderStatus.READY);
            couriers.setStatus(orderId, OrderStatus.PICKED_UP);
        });
        return view(orderId);
    }

    /**
     * @param orderId pedido.
     * @param courierId repartidor.
     * @param code código del cliente.
     * @return la entrega terminada; 5 fallos bloquean 15 minutos.
     */
    public CourierViews.Delivery complete(long orderId, long courierId, String code) {
        // El intento fallido tiene que quedar guardado: la excepción se lanza fuera de la transacción.
        boolean delivered = Boolean.TRUE.equals(transaction.execute(status -> {
            var order = own(orderId, courierId, OrderStatus.PICKED_UP);
            var now = Instant.now();
            if (order.codeBlockedUntil() != null && order.codeBlockedUntil().isAfter(now)) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                        "Demasiados códigos incorrectos. Espera 15 minutos.");
            }
            boolean right = MessageDigest.isEqual(order.deliveryCode().getBytes(StandardCharsets.UTF_8),
                    code.getBytes(StandardCharsets.UTF_8));
            if (right) {
                couriers.setStatus(orderId, OrderStatus.DELIVERED);
                announceDelivery(orderId, order.clientId());
                return true;
            }
            int attempts = order.codeAttempts() + 1;
            boolean block = attempts >= maxCodeAttempts;
            couriers.setCodeAttempts(orderId, block ? 0 : attempts, block ? now.plus(codeBlock) : null);
            return false;
        }));
        if (!delivered) {
            throw conflict("El código no coincide.");
        }
        log.info("event=order_delivered orderId={} courierId={}", orderId, courierId);
        return view(orderId);
    }

    /**
     * @param orderId pedido.
     * @return cliente, repartidor y estado.
     */
    public CourierViews.Tracking tracking(long orderId) {
        var order = couriers.find(orderId).orElseThrow(CourierService::missing);
        return new CourierViews.Tracking(order.clientId(), order.courierId(), order.status());
    }

    /**
     * Deja el aviso de entregado para dar puntos.
     * Los puntos salen de lo que se pagó en cada local, sin el envío.
     * @param orderId pedido.
     * @param clientId cliente.
     */
    private void announceDelivery(long orderId, long clientId) {
        var order = orders.find(orderId).orElseThrow(CourierService::missing);
        var stalls = orders.parts(orderId).stream()
                .filter(part -> part.status() != PartStatus.REJECTED)
                .map(part -> new OrderEvent.StallAmount(part.stallId(),
                        paid(order, part.stallId(), orders.items(part.id()))))
                .toList();
        outbox.add(OrderEvent.Type.DELIVERED, orderId, clientId, stalls);
    }

    /**
     * @param order pedido.
     * @param stallId local.
     * @param items sus productos.
     * @return lo pagado en ese local.
     */
    private static BigDecimal paid(Order order, long stallId, List<Item> items) {
        var amount = items.stream().map(CheckoutService::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return Long.valueOf(stallId).equals(order.discountStallId()) ? amount.subtract(order.discount()) : amount;
    }

    /**
     * @param orderId pedido.
     * @return la entrega con sus paradas.
     */
    private CourierViews.Delivery view(long orderId) {
        var order = orders.find(orderId).orElseThrow(CourierService::missing);
        var stops = orders.parts(orderId).stream()
                .filter(part -> part.status() != PartStatus.REJECTED)
                .map(part -> {
                    var items = orders.items(part.id());
                    return new CourierViews.Stop(part.stallId(), paid(order, part.stallId(), items), items);
                })
                .toList();
        return new CourierViews.Delivery(order.id(), order.marketId(), order.status(), order.deliveryAddress(),
                order.deliveryFee(), order.total(), stops, order.deliveryLatitude(), order.deliveryLongitude(),
                order.paymentMethod() == PaymentMethod.TRANSFER);
    }

    /**
     * Un pedido de otro repartidor se responde como si no existiera.
     * @param orderId pedido.
     * @param courierId repartidor.
     * @param expected estado requerido.
     * @return el pedido bloqueado, si es suyo.
     */
    private Assignment own(long orderId, long courierId, OrderStatus expected) {
        var order = couriers.lock(orderId)
                .filter(found -> Long.valueOf(courierId).equals(found.courierId()))
                .orElseThrow(CourierService::missing);
        if (order.status() != expected) {
            throw conflict("El pedido ya no admite ese cambio.");
        }
        return order;
    }

    /**
     * @param message motivo.
     * @return error 409.
     */
    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    /** @return error 404. */
    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "No existe.");
    }
}
