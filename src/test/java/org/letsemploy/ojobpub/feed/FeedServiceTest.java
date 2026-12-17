package org.letsemploy.ojobpub.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.letsemploy.ojobpub.ExperienceLevel;
import org.letsemploy.ojobpub.Job;
import org.letsemploy.ojobpub.JobType;
import org.letsemploy.ojobpub.Location;
import org.letsemploy.ojobpub.Salary;
import org.letsemploy.ojobpub.SalaryInterval;
import org.letsemploy.ojobpub.SchemaAssert;
import org.letsemploy.ojobpub.WorkLoad;
import org.letsemploy.ojobpub.WorkType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class FeedServiceTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-17T10:00:00.123Z"));
    private final List<Job> jobs = new ArrayList<>();
    private final Employer acme = new Employer("Acme", new Location("Zürich", "CH"), "Software", "https://acme.example");
    private final FeedService service = new FeedService(() -> jobs, new Normalizer(clock), acme, clock);

    private static Job.Builder job(String path, LocalDate publishedAt) {
        return Job.builder("Dev " + path, URI.create("https://acme.example/jobs/" + path), JobType.PERMANENT, "de", publishedAt);
    }

    private static JsonNode parse(Feed feed) {
        return JsonMapper.builder().build().readTree(feed.json());
    }

    @Test
    void documentHasExactShape() {
        jobs.add(job("1", LocalDate.of(2026, 12, 1)).location("Bern", "CH").description("<p>Build things</p>")
                .category("Engineering").referenceId("SE-1").startDate(LocalDate.of(2027, 1, 1))
                .endDate(LocalDate.of(2027, 12, 31)).applyBefore(LocalDate.of(2026, 12, 31))
                .experienceLevel(ExperienceLevel.MID).workType(WorkType.ON_SITE)
                .workLoad(new WorkLoad(new BigDecimal("80.0"), new BigDecimal("100")))
                .salary(new Salary(new BigDecimal("70000.00"), new BigDecimal("90000"), "CHF", SalaryInterval.YEARLY))
                .tags("java", "spring").build());

        Feed feed = service.build();
        SchemaAssert.assertValid(feed.json());

        JsonNode doc = parse(feed);
        assertThat(doc.get("version").asString()).isEqualTo("1.0");
        assertThat(doc.get("lastUpdated").asString()).isEqualTo("2026-12-17T10:00:00Z");
        JsonNode job = doc.get("jobs").get(0);
        assertThat(job.get("salary").get("min").isIntegralNumber()).isTrue();
        assertThat(job.get("salary").get("min").asLong()).isEqualTo(70000);
        assertThat(job.get("workLoad").get("minPercentage").isIntegralNumber()).isTrue();
        assertThat(job.get("workLoad").get("minPercentage").asInt()).isEqualTo(80);
        assertThat(job.get("workType").asString()).isEqualTo("on-site");
        assertThat(job.get("publishedAt").asString()).isEqualTo("2026-12-01");
        assertThat(new String(feed.json())).doesNotContain("null");
        assertThat(feed.lastUpdated()).isEqualTo(Instant.parse("2026-12-17T10:00:00Z"));
    }

    @Test
    void emptyJobListIsValidFeed() {
        FeedService empty = new FeedService(List::of, new Normalizer(clock), new Employer("Acme", null, null, null), clock);

        Feed feed = empty.build();

        SchemaAssert.assertValid(feed.json());
        assertThat(new String(feed.json())).contains("\"jobs\":[]").contains("\"employer\":{\"name\":\"Acme\",\"location\":{}}");
    }

    @Test
    void jobsAreSortedByPublishedAtDescThenUrl() {
        jobs.add(job("b", LocalDate.of(2026, 12, 1)).build());
        jobs.add(job("c", LocalDate.of(2026, 12, 5)).build());
        jobs.add(job("a", LocalDate.of(2026, 12, 1)).build());

        JsonNode list = parse(service.build()).get("jobs");

        assertThat(List.of(list.get(0), list.get(1), list.get(2))).extracting(n -> n.get("url").asString())
                .containsExactly("https://acme.example/jobs/c", "https://acme.example/jobs/a", "https://acme.example/jobs/b");
    }

    @Test
    void sameContentKeepsEtagAndLastUpdated() {
        jobs.add(job("a", LocalDate.of(2026, 12, 1)).build());
        jobs.add(job("b", LocalDate.of(2026, 12, 1)).build());
        jobs.add(job("c", LocalDate.of(2026, 12, 2)).build());
        Feed first = service.build();

        clock.advance(Duration.ofHours(1));
        Collections.reverse(jobs);
        Feed second = service.build();

        assertThat(second.etag()).isEqualTo(first.etag());
        assertThat(second.lastUpdated()).isEqualTo(first.lastUpdated());
        assertThat(second.json()).isEqualTo(first.json());
    }

    @Test
    void changedContentBumpsLastUpdated() {
        jobs.add(job("a", LocalDate.of(2026, 12, 1)).build());
        Feed first = service.build();

        clock.advance(Duration.ofHours(1));
        jobs.set(0, job("a", LocalDate.of(2026, 12, 1)).category("Changed").build());
        Feed second = service.build();

        assertThat(second.etag()).isNotEqualTo(first.etag());
        assertThat(second.lastUpdated()).isEqualTo(Instant.parse("2026-12-17T11:00:00Z"));
    }

    @Test
    void sourceExceptionIsUnavailable() {
        FeedService failing = new FeedService(() -> {
            throw new IllegalStateException("db down");
        }, new Normalizer(clock), acme, clock);

        assertThatThrownBy(failing::build).isInstanceOf(FeedUnavailableException.class);
    }

    @Test
    void nullListIsUnavailable() {
        FeedService nulls = new FeedService(() -> null, new Normalizer(clock), acme, clock);

        assertThatThrownBy(nulls::build).isInstanceOf(FeedUnavailableException.class);
    }

    @Test
    void listFailingOnReadIsUnavailable() {
        List<Job> lazy = new java.util.AbstractList<>() {
            @Override
            public Job get(int index) {
                throw new IllegalStateException("no session");
            }

            @Override
            public int size() {
                throw new IllegalStateException("no session");
            }
        };
        FeedService failing = new FeedService(() -> lazy, new Normalizer(clock), acme, clock);

        assertThatThrownBy(failing::build).isInstanceOf(FeedUnavailableException.class);
    }

    @Test
    void allJobsInvalidIsUnavailable() {
        jobs.add(Job.builder("A", URI.create("https://acme.example/a"), JobType.PERMANENT, "xx", LocalDate.of(2026, 12, 1)).build());
        jobs.add(Job.builder("B", URI.create("https://acme.example/b"), JobType.PERMANENT, "xx", LocalDate.of(2026, 12, 1)).build());

        assertThatThrownBy(service::build).isInstanceOf(FeedUnavailableException.class);
    }

    @Test
    void someJobsInvalidStillServes() {
        jobs.add(job("ok", LocalDate.of(2026, 12, 1)).build());
        jobs.add(Job.builder("B", URI.create("https://acme.example/b"), JobType.PERMANENT, "xx", LocalDate.of(2026, 12, 1)).build());

        assertThat(parse(service.build()).get("jobs").size()).isEqualTo(1);
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
