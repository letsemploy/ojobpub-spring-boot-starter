package org.letsemploy.ojobpub.feed;

import java.time.Instant;

/**
 * A built feed.
 *
 * @param json        the document, UTF-8
 * @param etag        content hash (unquoted lowercase hex), stable while employer and jobs are unchanged
 * @param lastUpdated when the content last changed
 */
public record Feed(byte[] json, String etag, Instant lastUpdated) {}
