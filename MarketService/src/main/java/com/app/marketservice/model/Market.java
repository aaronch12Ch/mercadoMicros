package com.app.marketservice.model;

import java.util.List;

public record Market(long id, long zoneId, String name, String address, Double latitude, Double longitude,
        List<String> photos) {
}
