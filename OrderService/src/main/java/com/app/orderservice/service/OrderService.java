package com.app.orderservice.service;

import com.app.orderservice.event.AuditOutbox;
import java.util.Map;
import com.app.orderservice.dto.Responses;
import com.app.orderservice.event.OrderEvent;
import com.app.orderservice.exception.ApiException;
import com.app.orderservice.model.Order;
import com.app.orderservice.model.OrderStatus;
import com.app.orderservice.model.Part;
import com.app.orderservice.model.PartStatus;
import com.app.orderservice.repository.OrderRepository;
import com.app.orderservice.repository.OutboxRepository;
import java.math.BigDecimal;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas y cambios de estado. */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final AuditOutbox audit;
    private final OrderRepository orders;
    private final OrderViews views;
    private final Shop shop;
    private final OutboxRepository outbox;

    OrderService(OrderRepository orders, OrderViews views, Shop shop, OutboxRepository outbox,
            AuditOutbox audit) {
        this.audit = audit;
        this.outbox = outbox;
        this.orders = orders;
        this.views = views;
        this.shop = shop;
    }

    public List<Responses.Order> list(long userId, boolean administrator, int page) {
        return orders.page(administrator ? null : userId, page).stream()
                .map(order -> views.forClient(order, order.clientId() == userId))
                .toList();
    }

    public Responses.Order get(long userId, boolean administrator, long id) {
        var order = visible(orders.find(id).orElse(null), userId, administrator);
        return views.forClient(order, order.clientId() == userId);
    }

    public List<Responses.StallOrder> ofWorker(long userId, int page) {
        return orders.partsOfStall(stallOf(userId), page).stream().map(views::forStall).toList();
    }

    @Transactional
    public Responses.StallOrder accept(long userId, long partId) {
        var order = open(ownPart(userId, partId).orderId());
        var part = orders.part(partId).orElseThrow();
        require(part.status() == PartStatus.PENDING);
        orders.setPart(part.id(), PartStatus.ACCEPTED, null);
        orders.update(order.id(), OrderStatus.PREPARING, order.decisionPending(), order.total(), null);
        return views.forStall(orders.part(partId).orElseThrow());
    }

    @Transactional
    public Responses.StallOrder ready(long userId, long partId) {
        var order = open(ownPart(userId, partId).orderId());
        var part = orders.part(partId).orElseThrow();
        require(part.status() == PartStatus.ACCEPTED);
        orders.setPart(part.id(), PartStatus.READY, null);
        finishIfReady(order, order.decisionPending(), order.total());
        return views.forStall(orders.part(partId).orElseThrow());
    }

    @Transactional
    public Responses.StallOrder reject(long userId, long partId, String reason) {
        var order = open(ownPart(userId, partId).orderId());
        var part = orders.part(partId).orElseThrow();
        require(part.status() == PartStatus.PENDING || part.status() == PartStatus.ACCEPTED);
        orders.setPart(part.id(), PartStatus.REJECTED, reason.strip());
        boolean nothingLeft = orders.parts(order.id()).stream().allMatch(p -> p.status() == PartStatus.REJECTED);
        if (nothingLeft) {
            orders.update(order.id(), OrderStatus.CANCELLED, false, order.total(), "Ningún local pudo surtirlo.");
            returnPoints(order);
        } else if (Long.valueOf(part.stallId()).equals(order.discountStallId())) {
            // El premio era de este local: se quita el descuento y regresan los puntos.
            var total = order.total().add(order.discount());
            orders.setDiscount(order.id(), null, BigDecimal.ZERO, total);
            orders.update(order.id(), order.status(), true, total, null);
            returnPoints(order);
        } else {
            // El cliente decide si sigue con el resto o cancela.
            orders.update(order.id(), order.status(), true, order.total(), null);
        }
        log.info("event=part_rejected orderId={} partId={}", order.id(), partId);
        return views.forStall(orders.part(partId).orElseThrow());
    }

    @Transactional
    public Responses.Order carryOn(long userId, long id) {
        var order = visible(orders.lock(id).orElse(null), userId, false);
        require(order.decisionPending() && isOpen(order));
        var total = orders.parts(id).stream()
                .filter(part -> part.status() != PartStatus.REJECTED)
                .flatMap(part -> orders.items(part.id()).stream())
                .map(CheckoutService::subtotal)
                .reduce(order.deliveryFee(), BigDecimal::add)
                .subtract(order.discount());
        orders.update(id, order.status(), false, total, null);
        finishIfReady(order, false, total);
        return views.forClient(orders.find(id).orElseThrow(), true);
    }

    @Transactional
    public Responses.Order cancel(long userId, boolean administrator, long id, String reason) {
        var order = visible(orders.lock(id).orElse(null), userId, administrator);
        boolean allowed = administrator
                ? order.status() != OrderStatus.DELIVERED && order.status() != OrderStatus.CANCELLED
                : order.decisionPending() && isOpen(order) || order.status() == OrderStatus.PLACED
                        && order.paidAt() == null && order.paymentReportedAt() == null;
        require(allowed);
        orders.update(id, OrderStatus.CANCELLED, false, order.total(), reason);
        returnPoints(order);
        if (administrator) {
            audit.record("ORDER", "CANCELLED", id, null, audit.toJson(Map.of("status", order.status())),
                    audit.toJson(Map.of("reason", reason)));
        }
        log.info("event=order_cancelled orderId={} by={}", id, userId);
        return views.forClient(orders.find(id).orElseThrow(), order.clientId() == userId);
    }

    private void returnPoints(Order order) {
        if (order.discountStallId() != null) {
            outbox.add(OrderEvent.Type.REDEMPTION_CANCELLED, order.id(), order.clientId(), List.of());
        }
    }

    private void finishIfReady(Order order, boolean decisionPending, BigDecimal total) {
        boolean ready = !decisionPending && orders.parts(order.id()).stream()
                .allMatch(part -> part.status() == PartStatus.READY || part.status() == PartStatus.REJECTED);
        if (ready) {
            orders.update(order.id(), OrderStatus.READY, false, total, null);
        }
    }

    private long stallOf(long userId) {
        return shop.stallOf(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "No tienes un local asignado."));
    }

    // Una parte ajena se responde igual que una que no existe.
    private Part ownPart(long userId, long partId) {
        long stall = stallOf(userId);
        return orders.part(partId).filter(part -> part.stallId() == stall)
                .orElseThrow(OrderService::missing);
    }

    private Order open(long orderId) {
        var order = orders.lock(orderId).orElseThrow(OrderService::missing);
        require(isOpen(order) && !order.awaitingPayment());
        return order;
    }

    private static boolean isOpen(Order order) {
        return order.status() == OrderStatus.PLACED || order.status() == OrderStatus.PREPARING;
    }

    private static Order visible(Order order, long userId, boolean administrator) {
        if (order == null || !administrator && order.clientId() != userId) {
            throw missing();
        }
        return order;
    }

    private static void require(boolean allowed) {
        if (!allowed) {
            throw new ApiException(HttpStatus.CONFLICT, "El pedido ya no admite ese cambio.");
        }
    }

    private static ApiException missing() {
        return new ApiException(HttpStatus.NOT_FOUND, "No existe.");
    }
}
