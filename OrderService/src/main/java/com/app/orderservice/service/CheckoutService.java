package com.app.orderservice.service;

import com.app.orderservice.dto.Requests;
import com.app.orderservice.dto.Responses;
import com.app.orderservice.event.OrderEvent;
import com.app.orderservice.exception.ApiException;
import com.app.orderservice.model.Item;
import com.app.orderservice.model.Order;
import com.app.orderservice.model.PaymentMethod;
import com.app.orderservice.repository.OrderRepository;
import com.app.orderservice.repository.OutboxRepository;
import com.app.orderservice.repository.PaymentRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);
    private static final SecureRandom random = new SecureRandom();

    private final OrderRepository orders;
    private final OrderViews views;
    private final Shop shop;
    private final TransactionTemplate transaction;
    private final Rewards rewards;
    private final OutboxRepository outbox;
    private final PaymentRepository payments;

    CheckoutService(OrderRepository orders, OrderViews views, Shop shop, TransactionTemplate transaction,
            Rewards rewards, OutboxRepository outbox, PaymentRepository payments) {
        this.payments = payments;
        this.rewards = rewards;
        this.outbox = outbox;
        this.orders = orders;
        this.views = views;
        this.shop = shop;
        this.transaction = transaction;
    }

    /**
     * Valida el carrito y crea el pedido.
     * @param clientId cliente.
     * @param request carrito y entrega.
     * @return el pedido; el mismo si se repite la petición.
     */
    public Responses.Order place(long clientId, Requests.Order request) {
        // Un doble clic devuelve el mismo pedido.
        var existing = orders.findByRequest(request.requestId());
        if (existing.isPresent()) {
            return same(existing.get(), clientId);
        }
        var market = shop.market(request.marketId())
                .orElseThrow(() -> invalid("El mercado no existe."));
        var parts = priceItems(request, market);
        var fee = fee(request, market);
        var total = parts.values().stream().flatMap(List::stream)
                .map(CheckoutService::subtotal)
                .reduce(fee, BigDecimal::add);
        var method = request.paymentMethod() == null ? PaymentMethod.CASH : request.paymentMethod();
        if (method == PaymentMethod.TRANSFER && payments.account().isEmpty()) {
            throw conflict("Todavía no se reciben transferencias. Elige efectivo.");
        }
        var code = String.format(Locale.ROOT, "%04d", random.nextInt(10_000));
        var reserved = new AtomicReference<Long>();
        try {
            var id = transaction.execute(status -> {
                long order = orders.create(request.requestId(), clientId, request.marketId(),
                        request.address().strip(), code, fee, total, request.latitude(),
                        request.longitude(), method);
                parts.forEach((stallId, items) -> {
                    long part = orders.createPart(order, stallId);
                    items.forEach(item -> orders.addItem(part, item));
                });
                if (request.rewardId() != null) {
                    reserved.set(order);
                    redeem(order, clientId, request.rewardId(), parts, total);
                }
                return order;
            });
            log.info("event=order_placed orderId={} clientId={}", id, clientId);
            return views.forClient(orders.find(id).orElseThrow(), true);
        } catch (DuplicateKeyException repeated) {
            return same(orders.findByRequest(request.requestId()).orElseThrow(() -> repeated), clientId);
        } catch (RuntimeException failure) {
            // Si no quedó claro que los puntos se apartaron, se pide devolverlos; no pasa nada si no lo estaban.
            if (reserved.get() != null) {
                outbox.add(OrderEvent.Type.REDEMPTION_CANCELLED, reserved.get(), clientId, List.of());
            }
            throw failure;
        }
    }

    /**
     * @param request compra.
     * @param market mercado.
     * @return el envío; error si cambió respecto a lo que vio el cliente.
     */
    private static BigDecimal fee(Requests.Order request, Shop.Market market) {
        if (market.latitude() != null && request.latitude() == null) {
            throw invalid("Marca tu punto en el mapa para calcular el envío.");
        }
        var fee = DeliveryFee.of(market, request.latitude(), request.longitude());
        if (request.expectedDeliveryFee() != null && request.expectedDeliveryFee().compareTo(fee) != 0) {
            throw conflict("El envío cambió a $" + fee.setScale(2, RoundingMode.HALF_UP) + ". Revisa tu carrito.");
        }
        return fee;
    }

    /**
     * Aplica un premio de puntos.
     * @param orderId pedido.
     * @param clientId cliente.
     * @param rewardId premio.
     * @param parts productos por local.
     * @param total total sin descuento.
     */
    private void redeem(long orderId, long clientId, long rewardId, Map<Long, List<Item>> parts,
            BigDecimal total) {
        var amounts = new LinkedHashMap<Long, BigDecimal>();
        parts.forEach((stallId, items) -> amounts.put(stallId,
                items.stream().map(CheckoutService::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add)));
        var redemption = rewards.redeem(orderId, clientId, rewardId, amounts);
        orders.setDiscount(orderId, redemption.stallId(), redemption.discount(),
                total.subtract(redemption.discount()));
    }

    /**
     * @param item producto.
     * @return precio por cantidad, a dos decimales.
     */
    static BigDecimal subtotal(Item item) {
        return item.unitPrice().multiply(item.quantity()).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * El precio, la calidad y la existencia salen del catálogo, nunca del navegador.
     * @param request carrito.
     * @param market mercado.
     * @return los productos agrupados por local, con precios del catálogo.
     */
    private LinkedHashMap<Long, List<Item>> priceItems(Requests.Order request, Shop.Market market) {
        var ids = request.items().stream().map(Requests.Line::stallProductId).toList();
        if (ids.stream().distinct().count() != ids.size()) {
            throw invalid("Hay un producto repetido en el carrito.");
        }
        var offers = shop.offers(ids).stream().collect(Collectors.toMap(Shop.Offer::id, Function.identity()));
        var stalls = market.stalls().stream().collect(Collectors.toMap(Shop.Stall::id, Shop.Stall::open));
        var parts = new LinkedHashMap<Long, List<Item>>();
        for (var line : request.items()) {
            var offer = offers.get(line.stallProductId());
            if (offer == null || !offer.available()) {
                throw conflict("Un producto del carrito ya no está disponible.");
            }
            if (!stalls.containsKey(offer.stallId())) {
                throw invalid("Todos los productos deben ser del mismo mercado.");
            }
            if (!stalls.get(offer.stallId())) {
                throw conflict("Un local del carrito está cerrado.");
            }
            if (offer.price().compareTo(line.expectedPrice()) != 0) {
                throw conflict("El precio de " + offer.productName() + " cambió a $"
                        + offer.price().setScale(2, RoundingMode.HALF_UP) + ". Revisa tu carrito.");
            }
            if ("PIECE".equals(offer.unit()) && line.quantity().stripTrailingZeros().scale() > 0) {
                throw invalid(offer.productName() + " se vende por pieza.");
            }
            parts.computeIfAbsent(offer.stallId(), stall -> new ArrayList<>())
                    .add(new Item(offer.id(), offer.productName(), offer.quality(), offer.unit(), offer.price(),
                            line.quantity()));
        }
        return parts;
    }

    /**
     * @param order pedido ya existente.
     * @param clientId quién repite.
     * @return ese pedido, si es suyo.
     */
    private Responses.Order same(Order order, long clientId) {
        if (order.clientId() != clientId) {
            throw conflict("Ese identificador ya se usó.");
        }
        return views.forClient(order, true);
    }

    /**
     * @param message motivo.
     * @return error 400.
     */
    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * @param message motivo.
     * @return error 409.
     */
    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }
}
