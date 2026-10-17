package com.analytics.alert.rule;

import com.analytics.alert.check.AlertChecker;
import com.analytics.alert.check.Conditions;
import com.analytics.alert.check.MetricClient;
import com.analytics.alert.history.MetricPointRepository;
import com.analytics.alert.rule.AlertDtos.Filter;
import com.analytics.alert.rule.AlertDtos.Point;
import com.analytics.alert.rule.AlertDtos.RuleRequest;
import com.analytics.alert.rule.AlertDtos.RuleResponse;
import com.analytics.common.datasource.DataSourceClient;
import com.analytics.common.datasource.SourceInfo;
import com.analytics.common.security.CurrentUser;
import com.analytics.common.web.NotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AlertRuleService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AlertRuleRepository rules;
    private final MetricPointRepository points;
    private final DataSourceClient dataSources;
    private final MetricClient metrics;
    private final AlertChecker checker;
    private final TransactionTemplate tx;
    private final int maxRules;

    public AlertRuleService(AlertRuleRepository rules, MetricPointRepository points, DataSourceClient dataSources,
                            MetricClient metrics, AlertChecker checker, TransactionTemplate tx,
                            @Value("${app.alerts.max-rules-per-user:100}") int maxRules) {
        this.rules = rules;
        this.points = points;
        this.dataSources = dataSources;
        this.metrics = metrics;
        this.checker = checker;
        this.tx = tx;
        this.maxRules = maxRules;
    }

    @Transactional(readOnly = true)
    public List<RuleResponse> list(String ownerId) {
        return rules.findAllByOwnerIdOrderByCreatedAtDesc(ownerId).stream().map(AlertRuleService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public RuleResponse get(String ownerId, UUID id) {
        return toResponse(owned(ownerId, id));
    }

    /**
     * Saves a rule and checks it at once. The number is computed before saving, so a rule that can
     * never be computed (a wrong column, for example) is refused with the reason.
     */
    public RuleResponse create(CurrentUser user, String accessToken, RuleRequest request) {
        SourceInfo source = source(request.dataSourceId(), accessToken);
        Double value = compute(user.id(), request);
        AlertRule rule = tx.execute(status -> {
            if (rules.countByOwnerId(user.id()) >= maxRules) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "You can have at most " + maxRules + " alerts. Delete one to add another.");
            }
            AlertRule created = new AlertRule(user.id(), user.email(), source.id());
            define(created, source, request);
            return rules.save(created);
        });
        checker.record(rule.getId(), value);
        return get(user.id(), rule.getId());
    }

    public RuleResponse update(CurrentUser user, String accessToken, UUID id, RuleRequest request) {
        AlertRule existing = owned(user.id(), id);
        if (!existing.getDataSourceId().equals(request.dataSourceId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "An alert's data source cannot be changed. Create a new alert instead.");
        }
        if (request.version() != null && request.version() != existing.getVersion()) {
            throw staleVersion();
        }
        SourceInfo source = source(request.dataSourceId(), accessToken);
        Double value = compute(user.id(), request);
        tx.executeWithoutResult(status -> {
            AlertRule rule = owned(user.id(), id);
            if (request.version() != null && request.version() != rule.getVersion()) {
                throw staleVersion();
            }
            rule.ownerEmail(user.email());
            define(rule, source, request);
        });
        if (Boolean.FALSE.equals(request.enabled())) {
            return get(user.id(), id);
        }
        checker.record(id, value);
        return get(user.id(), id);
    }

    @Transactional
    public void delete(String ownerId, UUID id) {
        rules.delete(owned(ownerId, id));
    }

    /** Checks a rule now, without waiting for its data to change. */
    public RuleResponse checkNow(String ownerId, UUID id) {
        checker.check(owned(ownerId, id));
        return get(ownerId, id);
    }

    @Transactional(readOnly = true)
    public List<Point> history(String ownerId, UUID id, int days) {
        owned(ownerId, id);
        Instant after = Instant.now().minus(Duration.ofDays(Math.max(1, Math.min(days, 365))));
        return points.findByRuleIdAndCheckedAtAfterOrderByCheckedAtDesc(id, after, Limit.of(500)).reversed().stream()
                .map(p -> new Point(p.getCheckedAt(), p.getValue()))
                .toList();
    }

    static ResponseStatusException staleVersion() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "This alert was changed somewhere else. Reload it and make your changes again.");
    }

    private void define(AlertRule rule, SourceInfo source, RuleRequest request) {
        rule.define(request.name().strip(), trim(source.name()), blankToNull(request.column()), request.aggregation(),
                JSON.writeValueAsString(request.filters() == null ? List.of() : request.filters()),
                request.condition(), request.threshold(),
                request.cooldownMinutes() == null ? 60 : request.cooldownMinutes(),
                !Boolean.FALSE.equals(request.notifyEmail()), !Boolean.FALSE.equals(request.enabled()));
    }

    private Double compute(String ownerId, RuleRequest request) {
        if (!Double.isFinite(request.threshold())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The limit must be a number.");
        }
        if (request.aggregation() != AlertRule.Aggregation.COUNT && blankToNull(request.column()) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose the column to calculate.");
        }
        try {
            return metrics.value(ownerId, request.dataSourceId(), blankToNull(request.column()), request.aggregation(),
                    JSON.writeValueAsString(request.filters() == null ? List.of() : request.filters()));
        } catch (MetricClient.MetricException e) {
            throw new ResponseStatusException(e.isUserFixable() ? HttpStatus.UNPROCESSABLE_ENTITY : HttpStatus.SERVICE_UNAVAILABLE,
                    e.getMessage());
        }
    }

    private SourceInfo source(UUID id, String accessToken) {
        try {
            return dataSources.get(id, accessToken);
        } catch (NotFoundException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That data source was not found.");
        }
    }

    private AlertRule owned(String ownerId, UUID id) {
        return rules.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new NotFoundException("Alert not found."));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String trim(String text) {
        return text == null ? "" : text.length() > 200 ? text.substring(0, 200) : text;
    }

    static RuleResponse toResponse(AlertRule r) {
        List<Filter> filters = JSON.readValue(r.getFilters(), new TypeReference<List<Filter>>() { });
        return new RuleResponse(r.getId(), r.getName(), r.getDataSourceId(), r.getDataSourceName(), r.getMeasureColumn(),
                r.getAggregation(), AlertChecker.label(r), filters, r.getCondition(), r.getThreshold(),
                Conditions.rule(r.getCondition(), r.getThreshold()), r.getCooldownMinutes(), r.isNotifyEmail(),
                r.isNotifyEmail() ? r.getOwnerEmail() : null, r.isEnabled(), r.getState(), r.getLastValue(),
                r.getLastCheckedAt(), r.getLastTriggeredAt(), r.getLastError(), r.getCreatedAt(), r.getUpdatedAt(),
                r.getVersion());
    }
}
