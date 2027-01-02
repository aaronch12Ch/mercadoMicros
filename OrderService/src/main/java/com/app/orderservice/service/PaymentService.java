package com.app.orderservice.service;

import com.app.orderservice.dto.Responses;
import com.app.orderservice.event.AuditOutbox;
import com.app.orderservice.event.OrderEvent;
import com.app.orderservice.exception.ApiException;
import com.app.orderservice.model.OrderStatus;
import com.app.orderservice.model.PaymentMethod;
import com.app.orderservice.repository.OrderRepository;
import com.app.orderservice.repository.OutboxRepository;
import com.app.orderservice.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Pago por transferencia confirmado a mano, depósitos a los locales y su cuota mensual. */
@Service
public class PaymentService {

    private static final Duration paymentWindow = Duration.ofMinutes(30);
    private static final ZoneId zone = ZoneId.of("America/Mexico_City");

    private final PaymentRepository payments;
    private final OrderRepository orders;
    private final OrderViews views;
    private final OutboxRepository outbox;
    private final AuditOutbox audit;

    PaymentService(PaymentRepository payments, OrderRepository orders, OrderViews views, OutboxRepository outbox,
            AuditOutbox audit) {
        this.payments = payments;
        this.orders = orders;
        this.views = views;
        this.outbox = outbox;
        this.audit = audit;
    }

    /** @return la cuenta de cobro; error si no hay. */
    public PaymentRepository.Account account() {
        return payments.account().orElseThrow(() -> missing("Todavía no se reciben transferencias."));
    }

    /**
     * @param administratorId quién guarda.
     * @param account cuenta con CLABE válida.
     */
    @Transactional
    public void saveAccount(long administratorId, PaymentRepository.Account account) {
        if (!validClabe(account.clabe())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La CLABE no es válida. Revisa los 18 dígitos.");
        }
        payments.saveAccount(account);
        // A dónde llega el dinero es lo más delicado: queda en el historial.
        audit.record("PAYMENT_ACCOUNT", "UPDATED", 1L, null, null,
                audit.toJson(Map.of("clabeEnd", account.clabe().substring(14), "bank", account.bank())));
    }

    /**
     * El cliente dice que ya transfirió; no prueba nada, solo evita que el pedido venza.
     * @param clientId cliente.
     * @param orderId pedido.
     * @return el pedido.
     */
    @Transactional
    public Responses.Order report(long clientId, long orderId) {
        var order = orders.lock(orderId).filter(found -> found.clientId() == clientId)
                .orElseThrow(() -> missing("No existe."));
        require(order.awaitingPayment() && order.status() == OrderStatus.PLACED);
        payments.report(orderId, Instant.now());
        return views.forClient(orders.find(orderId).orElseThrow(), true);
    }

    /**
     * @param administratorId quién confirma.
     * @param orderId pedido.
     * @return el pedido pagado.
     */
    @Transactional
    public Responses.Order confirm(long administratorId, long orderId) {
        var order = orders.lock(orderId).orElseThrow(() -> missing("No existe."));
        require(order.paymentMethod() == PaymentMethod.TRANSFER && order.paidAt() == null
                && order.status() == OrderStatus.PLACED);
        payments.confirm(orderId, administratorId, Instant.now());
        audit.record("ORDER", "PAYMENT_CONFIRMED", orderId, null, null,
                audit.toJson(Map.of("amount", order.total())));
        return views.forClient(orders.find(orderId).orElseThrow(), false);
    }

    /** Cada minuto cancela las transferencias sin avisar en 30 minutos. */
    @Scheduled(fixedDelayString = "${app.payment-delay:PT1M}", initialDelayString = "${app.payment-delay:PT1M}")
    @Transactional
    public void expireUnpaid() {
        payments.expire(Instant.now().minus(paymentWindow)).stream()
                .filter(PaymentRepository.Expired::redeemed)
                .forEach(order -> outbox.add(OrderEvent.Type.REDEMPTION_CANCELLED, order.orderId(), order.clientId(),
                        List.of()));
    }

    /** @return cuentas de los locales del mes actual. */
    public List<PaymentRepository.Stall> stalls() {
        return payments.stalls(month());
    }

    /**
     * @param stallId local.
     * @param amount monto, que debe coincidir con lo que se debe.
     */
    @Transactional
    public void deposit(long stallId, BigDecimal amount) {
        // Si entró otro pedido desde que se vio el monto, no se marca como depositado algo que no se pagó.
        if (payments.owedTo(stallId).compareTo(amount) != 0) {
            throw new ApiException(HttpStatus.CONFLICT, "El monto cambió. Vuelve a revisarlo.");
        }
        payments.settle(stallId, Instant.now());
        audit.record("STALL", "DEPOSITED", stallId, null, null, audit.toJson(Map.of("amount", amount)));
    }

    /** @return lo que se debe a los repartidores. */
    public List<PaymentRepository.Courier> couriers() {
        return payments.couriers();
    }

    /**
     * @param courierId repartidor.
     * @param amount monto que debe coincidir.
     */
    @Transactional
    public void depositToCourier(long courierId, BigDecimal amount) {
        if (payments.owedToCourier(courierId).compareTo(amount) != 0) {
            throw new ApiException(HttpStatus.CONFLICT, "El monto cambió. Vuelve a revisarlo.");
        }
        payments.settleCourier(courierId, Instant.now());
        audit.record("USER", "DEPOSITED", courierId, null, null, audit.toJson(Map.of("amount", amount)));
    }

    /**
     * @param stallId local.
     * @param fee cuota mensual.
     */
    @Transactional
    public void setFee(long stallId, BigDecimal fee) {
        payments.setFee(stallId, fee);
        audit.record("STALL", "FEE_CHANGED", stallId, null, null, audit.toJson(Map.of("monthlyFee", fee)));
    }

    /**
     * @param administratorId quién anota.
     * @param stallId local.
     */
    @Transactional
    public void payFee(long administratorId, long stallId) {
        payments.payFee(stallId, month(), administratorId);
        audit.record("STALL", "FEE_PAID", stallId, null, null, audit.toJson(Map.of("month", month())));
    }

    /**
     * @param clabe 18 dígitos.
     * @return true si el dígito verificador coincide.
     */
    static boolean validClabe(String clabe) {
        if (clabe == null || !clabe.matches("[0-9]{18}")) {
            return false;
        }
        int[] weights = {3, 7, 1};
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (clabe.charAt(i) - '0') * weights[i % 3] % 10;
        }
        return (10 - sum % 10) % 10 == clabe.charAt(17) - '0';
    }

    /** @return el mes actual en la Ciudad de México. */
    private static String month() {
        return YearMonth.now(zone).toString();
    }

    /** @param allowed si el cambio es válido; si no, error 409. */
    private static void require(boolean allowed) {
        if (!allowed) {
            throw new ApiException(HttpStatus.CONFLICT, "El pedido ya no admite ese cambio.");
        }
    }

    /**
     * @param message mensaje.
     * @return error 404.
     */
    private static ApiException missing(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, message);
    }
}
