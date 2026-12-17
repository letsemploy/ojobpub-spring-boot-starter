package org.letsemploy.ojobpub.feed;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import org.letsemploy.ojobpub.Job;
import org.letsemploy.ojobpub.JobSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds the feed on every call. {@code lastUpdated} changes only when the content does.
 * shortcut: state is in memory, so a restart bumps lastUpdated once and instances may disagree; add a pluggable store if that matters.
 */
public final class FeedService {

    private static final Logger log = LoggerFactory.getLogger(FeedService.class);
    private static final Comparator<Job> ORDER =
            Comparator.comparing(Job::publishedAt).reversed().thenComparing(job -> job.url().toString());

    // private mapper: the application's Jackson settings must not change the document
    private final JsonMapper mapper = JsonMapper.builder()
            .changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(JsonInclude.Include.NON_EMPTY)
                    .withContentInclusion(JsonInclude.Include.NON_EMPTY))
            .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
            .build();

    private final JobSource source;
    private final Normalizer normalizer;
    private final Employer employer;
    private final Clock clock;
    private State state;
    private List<Issue> lastIssues = List.of();

    private record State(String hash, Instant lastUpdated) {}

    private record Document(String version, String lastUpdated, Employer employer,
            @JsonInclude(JsonInclude.Include.ALWAYS) List<Job> jobs) {}

    public FeedService(JobSource source, Normalizer normalizer, Employer employer, Clock clock) {
        this.source = source;
        this.normalizer = normalizer;
        this.employer = normalizer.employer(employer);
        this.clock = clock;
    }

    /** Builds the feed; throws {@link FeedUnavailableException} if there is nothing trustworthy to serve. */
    public Feed build() {
        List<Job> raw;
        try {
            raw = source.jobs();
        } catch (RuntimeException e) {
            log.error("oJobPub: JobSource failed, serving 503", e);
            throw new FeedUnavailableException("JobSource failed", e);
        }
        if (raw == null) {
            log.error("oJobPub: JobSource returned null, serving 503");
            throw new FeedUnavailableException("JobSource returned null", null);
        }
        Normalizer.Result result = normalizer.jobs(raw, employer.location());
        logIssues(result.issues());
        if (result.jobs().isEmpty() && !result.issues().isEmpty()) {
            log.error("oJobPub: all {} jobs are invalid, serving 503", result.issues().size());
            throw new FeedUnavailableException("all " + result.issues().size() + " jobs are invalid", null);
        }
        List<Job> jobs = new ArrayList<>(result.jobs());
        jobs.sort(ORDER);

        String hash = sha256(mapper.writeValueAsBytes(List.of(employer, jobs)));
        State current = update(hash);
        String lastUpdated = DateTimeFormatter.ISO_INSTANT.format(current.lastUpdated());
        byte[] json = mapper.writeValueAsBytes(new Document("1.0", lastUpdated, employer, jobs));
        return new Feed(json, hash.substring(0, 32), current.lastUpdated());
    }

    private synchronized State update(String hash) {
        if (state == null || !state.hash().equals(hash)) {
            state = new State(hash, clock.instant().truncatedTo(ChronoUnit.SECONDS));
        }
        return state;
    }

    private synchronized void logIssues(List<Issue> issues) {
        if (issues.equals(lastIssues)) {
            return; // crawlers fetch repeatedly; log each set of issues once
        }
        lastIssues = issues;
        for (Issue issue : issues) {
            log.warn("oJobPub: job {} left out of the feed: {}", issue.job(), String.join(", ", issue.reasons()));
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
