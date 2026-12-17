package org.letsemploy.ojobpub;

import java.util.List;

/**
 * Supplies the jobs to publish. Register exactly one implementation as a bean; it is called on
 * every feed request, so cache inside it if loading the jobs is expensive.
 */
@FunctionalInterface
public interface JobSource {

    /** The open jobs. Invalid jobs are left out of the feed and logged, they never break it. */
    List<Job> jobs();
}
