package com.app.orderservice.service;

import com.app.orderservice.dto.Responses;
import com.app.orderservice.model.Order;
import com.app.orderservice.model.Part;
import com.app.orderservice.repository.OrderRepository;
import org.springframework.stereotype.Component;

@Component
public class OrderViews {

    private final OrderRepository orders;

    OrderViews(OrderRepository orders) {
        this.orders = orders;
    }

    /**
     * @param order pedido.
     * @param owner si lo ve su dueño (incluye el código de entrega).
     * @return el pedido para mostrar.
     */
    Responses.Order forClient(Order order, boolean owner) {
        var parts = orders.parts(order.id()).stream()
                .map(part -> new Responses.Part(part.id(), part.stallId(), part.status(), part.rejectReason(),
                        orders.items(part.id())))
                .toList();
        return new Responses.Order(order.id(), order.marketId(), order.status(), order.deliveryAddress(),
                owner ? order.deliveryCode() : null, order.deliveryFee(), order.discount(), order.total(),
                order.cancelReason(), order.decisionPending(), order.createdAt(), parts, order.deliveryLatitude(),
                order.deliveryLongitude(), order.paymentMethod(), order.paymentReportedAt() != null,
                order.paidAt() != null, order.paidAmount());
    }

    /**
     * @param part parte de un local.
     * @return lo que ve el local.
     */
    Responses.StallOrder forStall(Part part) {
        var order = orders.find(part.orderId()).orElseThrow();
        return new Responses.StallOrder(part.id(), order.id(), part.status(), order.status(), order.createdAt(),
                orders.items(part.id()), order.paymentMethod());
    }
}
