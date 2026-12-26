package com.app.auditservice.model;

import java.time.Instant;
import tools.jackson.databind.JsonNode;

public record Entry(long id, String entity, String action, long entityId, Long stallId, Long authorId,
        String authorName, String authorEmail, String authorRole, JsonNode oldValue, JsonNode newValue,
        Instant occurredAt) {
}
