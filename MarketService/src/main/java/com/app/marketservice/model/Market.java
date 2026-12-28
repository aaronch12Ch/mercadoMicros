package com.app.marketservice.model;

public record Market(long id, long zoneId, String name, String address, Double latitude, Double longitude) {
}
