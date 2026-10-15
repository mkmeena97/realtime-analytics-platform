package com.analytics.dashboard.share;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class ShareDtos {

    private ShareDtos() {
    }

    public record ShareRequest(@NotBlank @Email @Size(max = 320) String email) {
    }

    public record ShareResponse(String recipientId, String email, String name, Instant sharedAt) {
    }

    /** A dashboard someone shared with the current user. */
    public record SharedDashboardSummary(UUID id, String name, String description, int widgetCount, String sharedBy,
                                         Instant sharedAt, Instant updatedAt) {
    }
}
