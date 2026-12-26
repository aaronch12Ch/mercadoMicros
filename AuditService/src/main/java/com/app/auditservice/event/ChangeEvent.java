package com.app.auditservice.event;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public record ChangeEvent(UUID eventId, String entity, String action, long entityId, Long stallId, long authorId,
        String authorRole, JsonNode oldValue, JsonNode newValue, Instant occurredAt) {
}
