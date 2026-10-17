package com.analytics.alert.rule;

import com.analytics.alert.rule.AlertDtos.Point;
import com.analytics.alert.rule.AlertDtos.RuleRequest;
import com.analytics.alert.rule.AlertDtos.RuleResponse;
import com.analytics.common.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** The signed-in user's alert rules. Analysts and Admins manage them; another user's rule answers 404. */
@RestController
@RequestMapping("/alerts/rules")
@PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
public class AlertRuleController {

    private final AlertRuleService service;

    public AlertRuleController(AlertRuleService service) {
        this.service = service;
    }

    @GetMapping
    public List<RuleResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(CurrentUser.from(jwt).id());
    }

    @GetMapping("/{id}")
    public RuleResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.get(CurrentUser.from(jwt).id(), id);
    }

    /** Saves the rule and checks it straight away (an alert may fire at once). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RuleResponse create(@Valid @RequestBody RuleRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.create(CurrentUser.from(jwt), jwt.getTokenValue(), request);
    }

    @PutMapping("/{id}")
    public RuleResponse update(@PathVariable UUID id, @Valid @RequestBody RuleRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.update(CurrentUser.from(jwt), jwt.getTokenValue(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        service.delete(CurrentUser.from(jwt).id(), id);
    }

    @PostMapping("/{id}/check")
    public RuleResponse check(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.checkNow(CurrentUser.from(jwt).id(), id);
    }

    /** The rule's number at each check over the last {@code days} days (at most 500 points), oldest first. */
    @GetMapping("/{id}/history")
    public List<Point> history(@PathVariable UUID id, @RequestParam(defaultValue = "30") int days, @AuthenticationPrincipal Jwt jwt) {
        return service.history(CurrentUser.from(jwt).id(), id, days);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail concurrentEdit() {
        return AlertRuleService.staleVersion().getBody();
    }
}
