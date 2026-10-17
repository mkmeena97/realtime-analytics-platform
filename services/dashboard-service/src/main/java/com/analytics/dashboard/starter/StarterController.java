package com.analytics.dashboard.starter;

import com.analytics.common.security.CurrentUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The home page asks for this: it creates any missing overview dashboards and says which is which. */
@RestController
public class StarterController {

    private final StarterService service;

    public StarterController(StarterService service) {
        this.service = service;
    }

    @PostMapping("/dashboards/starters")
    public List<StarterService.StarterResponse> ensure(@AuthenticationPrincipal Jwt jwt) {
        return service.ensure(CurrentUser.from(jwt).id(), jwt.getTokenValue());
    }
}
