package com.app.marketservice.model;

public record Stall(long id, long marketId, String name, String number, String imageUrl, boolean open,
        long version) {
}
