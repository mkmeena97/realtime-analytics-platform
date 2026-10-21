package com.analytics.datasource.hook;

import com.analytics.common.security.CurrentUser;
import com.analytics.datasource.source.DataSource;
import com.analytics.datasource.source.DataSourceController.DataSourceResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The owner's side of webhooks: create a webhook source, get a new token, or turn an API source's webhook off. */
@RestController
@RequestMapping("/datasources")
@PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
public class WebhookSourceController {

    private final WebhookService service;

    public WebhookSourceController(WebhookService service) {
        this.service = service;
    }

    public record PushSourceRequest(@NotBlank @Size(max = 200) String name, @NotNull DataSource.PushMode mode) {
    }

    /** The source, and its token (shown this once). */
    public record WithTokenResponse(DataSourceResponse source, String token) {
    }

    @PostMapping("/push")
    @ResponseStatus(HttpStatus.CREATED)
    public WithTokenResponse create(@Valid @RequestBody PushSourceRequest request, @AuthenticationPrincipal Jwt jwt) {
        WebhookService.WithToken created = service.createPushSource(CurrentUser.from(jwt).id(), request.name(), request.mode());
        return new WithTokenResponse(DataSourceResponse.summary(created.source()), created.token());
    }

    @PostMapping("/{id}/hook-token")
    public WithTokenResponse newToken(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        WebhookService.WithToken created = service.newToken(CurrentUser.from(jwt).id(), id);
        return new WithTokenResponse(DataSourceResponse.summary(created.source()), created.token());
    }

    @DeleteMapping("/{id}/hook-token")
    public DataSourceResponse removeToken(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return DataSourceResponse.summary(service.removeToken(CurrentUser.from(jwt).id(), id));
    }
}
