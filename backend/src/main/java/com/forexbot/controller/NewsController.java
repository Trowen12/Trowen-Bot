package com.forexbot.controller;

import com.forexbot.dto.NewsEventRequest;
import com.forexbot.dto.NewsFeedStatus;
import com.forexbot.entity.NewsEvent;
import com.forexbot.service.NewsEventService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/news")
public class NewsController {
    private final NewsEventService newsEventService;
    private final String ingestToken;

    public NewsController(NewsEventService newsEventService,
                          @Value("${forexbot.news.ingest-token:}") String ingestToken) {
        this.newsEventService = newsEventService;
        this.ingestToken = ingestToken;
    }

    @GetMapping("/status")
    public NewsFeedStatus status() {
        return newsEventService.status();
    }

    @GetMapping("/events")
    public List<NewsEvent> events(@RequestParam(required = false) Instant since) {
        return newsEventService.upcoming(since == null ? Instant.now() : since);
    }

    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    public NewsEvent ingest(
            @RequestHeader(name = "X-News-Ingest-Token", required = false) String suppliedToken,
            @Valid @RequestBody NewsEventRequest request) {
        if (ingestToken == null || ingestToken.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "News ingestion token is not configured");
        }
        if (suppliedToken == null || !MessageDigest.isEqual(
                ingestToken.getBytes(StandardCharsets.UTF_8),
                suppliedToken.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid news ingestion token");
        }
        return newsEventService.ingest(request);
    }
}
