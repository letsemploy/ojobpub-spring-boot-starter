package org.letsemploy.ojobpub.feed;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Serves the feed at the well-known path. HEAD, If-None-Match and If-Modified-Since are handled by Spring MVC. */
@RestController
public class FeedController {

    public static final String PATH = "/.well-known/ojobpub.json";

    private final FeedService service;

    public FeedController(FeedService service) {
        this.service = service;
    }

    @GetMapping(PATH)
    public ResponseEntity<byte[]> feed() {
        Feed feed = service.build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header("Cache-Control", "public, max-age=900")
                .header("Access-Control-Allow-Origin", "*")
                .eTag(feed.etag())
                .lastModified(feed.lastUpdated())
                .body(feed.json());
    }

    @ExceptionHandler(FeedUnavailableException.class)
    public ResponseEntity<Void> unavailable() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }
}
