package com.analytics.alert.report;

import com.analytics.alert.report.ReportDtos.ReportRequest;
import com.analytics.alert.report.ReportDtos.ReportResponse;
import com.analytics.alert.report.ReportDtos.RunResponse;
import com.analytics.common.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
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

/** The signed-in user's scheduled reports. Analysts and Admins manage them. */
@RestController
@RequestMapping("/reports")
@PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping
    public List<ReportResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(CurrentUser.from(jwt).id());
    }

    @GetMapping("/{id}")
    public ReportResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.get(CurrentUser.from(jwt).id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse create(@Valid @RequestBody ReportRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.create(CurrentUser.from(jwt).id(), name(jwt), request);
    }

    @PutMapping("/{id}")
    public ReportResponse update(@PathVariable UUID id, @Valid @RequestBody ReportRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.update(CurrentUser.from(jwt).id(), name(jwt), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        service.delete(CurrentUser.from(jwt).id(), id);
    }

    @GetMapping("/{id}/runs")
    public List<RunResponse> runs(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.runs(CurrentUser.from(jwt).id(), id);
    }

    /** Sends now: {@code to=me} (a test, the default) or {@code to=everyone}. */
    @PostMapping("/{id}/send")
    public RunResponse send(@PathVariable UUID id, @RequestParam(name = "to", defaultValue = "me") String to,
                            @AuthenticationPrincipal Jwt jwt) {
        CurrentUser user = CurrentUser.from(jwt);
        return service.sendNow(user.id(), user.email(), id, "everyone".equals(to));
    }

    private static String name(Jwt jwt) {
        String name = jwt.getClaimAsString("name");
        if (name == null || name.isBlank()) {
            name = jwt.getClaimAsString("preferred_username");
        }
        return name == null || name.length() <= 200 ? name : name.substring(0, 200);
    }
}
