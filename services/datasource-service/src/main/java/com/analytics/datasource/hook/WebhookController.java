package com.analytics.datasource.hook;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/**
 * Where other systems send data: {@code POST /hooks/{sourceId}} with the token in the
 * X-Webhook-Token header (or, for senders that cannot set headers, a {@code token} query
 * parameter). No user login: the token is the credential. Answers 202 Accepted, because the
 * records are added to the data a moment later.
 */
@RestController
public class WebhookController {

    public static final String TOKEN_HEADER = "X-Webhook-Token";

    private final WebhookService service;

    public WebhookController(WebhookService service) {
        this.service = service;
    }

    @PostMapping("/hooks/{id}")
    public ResponseEntity<Map<String, Object>> receive(@PathVariable UUID id,
                                                       @RequestHeader(name = TOKEN_HEADER, required = false) String header,
                                                       @RequestParam(name = "token", required = false) String query,
                                                       HttpServletRequest request) throws IOException {
        String token = header != null && !header.isBlank() ? header : query;
        WebhookService.Receipt receipt = service.receive(id, token, request.getInputStream());
        Map<String, Object> body = receipt.refreshRequested()
                ? Map.of("status", "refreshing", "message", "The data will be fetched again within a few seconds.")
                : Map.of("status", "accepted", "accepted", receipt.accepted(),
                "message", "The records will be added within a few seconds.");
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(body);
    }
}
