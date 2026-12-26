package com.app.catalogservice.model;

public record Product(long id, long categoryId, String name, Unit unit, String imageUrl) {
}
