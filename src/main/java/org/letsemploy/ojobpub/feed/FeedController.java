package org.letsemploy.ojobpub.feed;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

/**
 * Serves the feed at the well-known path. Routed by a {@code RouterFunction} bean of the
 * auto-configuration, not a {@code @Controller}, so an application whose component scan covers this
 * package does not pick it up. HEAD, If-None-Match and If-Modified-Since are handled by Spring MVC.
 */
public class FeedController {

    public static final String PATH = "/.well-known/ojobpub.json";

    private final FeedService service;

    public FeedController(FeedService service) {
        this.service = service;
    }

    public ServerResponse feed(ServerRequest request) {
        Feed feed;
        try {
            feed = service.build();
        } catch (FeedUnavailableException e) {
            return ServerResponse.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        return ServerResponse.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header("Cache-Control", "public, max-age=900")
                .header("Access-Control-Allow-Origin", "*")
                .eTag(feed.etag())
                .lastModified(feed.lastUpdated())
                .body(feed.json());
    }
}
