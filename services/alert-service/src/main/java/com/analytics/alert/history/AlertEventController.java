package com.analytics.alert.history;

import com.analytics.alert.rule.AlertDtos.EventResponse;
import com.analytics.common.security.CurrentUser;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The alerts that fired for the signed-in user: the notification list and its unread count. */
@RestController
@RequestMapping("/alerts/events")
public class AlertEventController {

    private final AlertEventRepository events;

    public AlertEventController(AlertEventRepository events) {
        this.events = events;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<EventResponse> list(@RequestParam(required = false) UUID ruleId,
                                    @RequestParam(defaultValue = "50") int limit, @AuthenticationPrincipal Jwt jwt) {
        String owner = CurrentUser.from(jwt).id();
        Limit max = Limit.of(Math.max(1, Math.min(limit, 200)));
        List<AlertEvent> found = ruleId == null
                ? events.findByOwnerIdOrderByTriggeredAtDesc(owner, max)
                : events.findByOwnerIdAndRuleIdOrderByTriggeredAtDesc(owner, ruleId, max);
        return found.stream().map(e -> new EventResponse(e.getId(), e.getRuleId(), e.getRuleName(), e.getMessage(), e.getValue(),
                e.getPreviousValue(), e.getTriggeredAt(), e.getReadAt() != null, e.getEmailStatus().name())).toList();
    }

    @GetMapping("/unread-count")
    @Transactional(readOnly = true)
    public Map<String, Long> unread(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("count", events.countByOwnerIdAndReadAtIsNull(CurrentUser.from(jwt).id()));
    }

    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void markAllRead(@AuthenticationPrincipal Jwt jwt) {
        events.markAllRead(CurrentUser.from(jwt).id(), Instant.now());
    }
}
