package com.app.orderservice.model;

public record Part(long id, long orderId, long stallId, PartStatus status, String rejectReason) {
}
