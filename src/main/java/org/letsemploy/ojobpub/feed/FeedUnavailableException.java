package org.letsemploy.ojobpub.feed;

/** The feed cannot be built; served as 503 instead of a feed that would tell consumers all jobs are gone. */
public class FeedUnavailableException extends RuntimeException {

    public FeedUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
