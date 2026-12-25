package com.app.deliveryservice.model;

import java.time.Instant;

public record Point(double latitude, double longitude, Instant at) {
}
