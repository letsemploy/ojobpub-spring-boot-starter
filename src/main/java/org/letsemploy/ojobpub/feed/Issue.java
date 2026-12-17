package org.letsemploy.ojobpub.feed;

import java.util.List;

/**
 * A job left out of the feed.
 *
 * @param job     the job's {@code referenceId}, else its url, else its title, else {@code #<index>}
 * @param reasons why it was left out
 */
public record Issue(String job, List<String> reasons) {}
