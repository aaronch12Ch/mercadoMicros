package com.app.marketservice.model;

public record Stall(long id, long marketId, String name, String number, String imageUrl, String imageUrl2,
        boolean open, long version, boolean authorized) {
}
