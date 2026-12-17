package org.letsemploy.ojobpub.feed;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.letsemploy.ojobpub.Job;
import org.letsemploy.ojobpub.JobType;
import org.letsemploy.ojobpub.Location;
import org.letsemploy.ojobpub.Salary;
import org.letsemploy.ojobpub.SalaryInterval;
import org.letsemploy.ojobpub.WorkLoad;
import org.junit.jupiter.api.Test;

class NormalizerTest {

    private static final Location HQ = new Location("Zürich", "CH");

    private final Normalizer normalizer =
            new Normalizer(Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneId.of("Europe/Zurich")));

    private static Job.Builder builder() {
        return Job.builder("Java Developer", URI.create("https://example.com/jobs/1"), JobType.PERMANENT, "de",
                LocalDate.of(2026, 12, 1)).location("Bern", "CH");
    }

    private static Job valid() {
        return builder().build();
    }

    private Normalizer.Result normalize(Job... jobs) {
        return normalizer.jobs(Arrays.asList(jobs), HQ);
    }

    private Job single(Job job) {
        Normalizer.Result result = normalize(job);
        assertThat(result.issues()).isEmpty();
        assertThat(result.jobs()).hasSize(1);
        return result.jobs().get(0);
    }

    private Issue singleIssue(Job job) {
        Normalizer.Result result = normalize(job);
        assertThat(result.jobs()).isEmpty();
        assertThat(result.issues()).hasSize(1);
        return result.issues().get(0);
    }

    @Test
    void validJobPassesUnchanged() {
        assertThat(single(valid())).isEqualTo(valid());
    }

    @Test
    void textStripsScriptStyleAndTags() {
        assertThat(Normalizer.text("<p>Hi <b>there</b></p><script>alert(1)</script><style>p{}</style>", 1000))
                .isEqualTo("Hi there");
    }

    @Test
    void textDecodesEntitiesAndCollapsesWhitespace() {
        assertThat(Normalizer.text("Caf&eacute; &amp;\n\n  Bar&nbsp;", 1000)).isEqualTo("Café & Bar");
    }

    @Test
    void descriptionIsTruncatedAtWordBoundary() {
        String description = single(builder().description("word ".repeat(240)).build()).description();

        assertThat(description.codePointCount(0, description.length())).isLessThanOrEqualTo(1000);
        assertThat(description).endsWith("…");
        assertThat(description.charAt(description.length() - 2)).isNotEqualTo(' ');
        assertThat(description).doesNotContain("wor…");
    }

    @Test
    void truncationDoesNotSplitSurrogatePairs() {
        String description = single(builder().description("a".repeat(998) + "😀😀😀").build()).description();

        assertThat(description.codePointCount(0, description.length())).isLessThanOrEqualTo(1000);
        assertThat(description).endsWith("…");
        String beforeEllipsis = description.substring(0, description.length() - 1);
        assertThat(beforeEllipsis).endsWith("😀");
    }

    @Test
    void titleOver255IsTruncated() {
        Job job = Job.builder("t".repeat(300), URI.create("https://example.com/jobs/1"), JobType.PERMANENT, "de",
                LocalDate.of(2026, 12, 1)).location("Bern", "CH").build();

        String title = single(job).title();
        assertThat(title.codePointCount(0, title.length())).isEqualTo(255);
    }

    @Test
    void blankOptionalStringsAreDropped() {
        assertThat(single(builder().category("  ").referenceId("").build()).category()).isNull();
    }

    @Test
    void languageIsLowercasedAndChecked() {
        Job upper = Job.builder("Dev", URI.create("https://example.com/jobs/1"), JobType.PERMANENT, "DE",
                LocalDate.of(2026, 12, 1)).location("Bern", "CH").build();
        assertThat(single(upper).language()).isEqualTo("de");

        Job unknown = Job.builder("Dev", URI.create("https://example.com/jobs/1"), JobType.PERMANENT, "xx",
                LocalDate.of(2026, 12, 1)).location("Bern", "CH").build();
        assertThat(singleIssue(unknown).reasons()).anyMatch(r -> r.contains("language"));
    }

    @Test
    void countryIsUppercasedOrDropped() {
        Job job = Job.builder("Dev", URI.create("https://example.com/jobs/1"), JobType.PERMANENT, "de",
                LocalDate.of(2026, 12, 1)).location("Bern", "ch").location("Basel", "Schweiz").location(null, "ZZ").build();

        assertThat(single(job).locations()).containsExactly(new Location("Bern", "CH"), new Location("Basel", null));
    }

    @Test
    void jobWithoutLocationGetsHeadquarters() {
        Job job = Job.builder("Dev", URI.create("https://example.com/jobs/1"), JobType.PERMANENT, "de",
                LocalDate.of(2026, 12, 1)).build();

        assertThat(single(job).locations()).containsExactly(HQ);
    }

    @Test
    void jobWithoutLocationAndHeadquartersIsIssue() {
        Job job = Job.builder("Dev", URI.create("https://example.com/jobs/1"), JobType.PERMANENT, "de",
                LocalDate.of(2026, 12, 1)).build();

        Normalizer.Result result = normalizer.jobs(List.of(job), new Location(null, null));

        assertThat(result.jobs()).isEmpty();
        assertThat(result.issues()).singleElement().satisfies(i -> assertThat(i.reasons()).anyMatch(r -> r.contains("location")));
    }

    @Test
    void duplicateLocationsAreMerged() {
        assertThat(single(builder().location("Bern", "CH").build()).locations()).containsExactly(new Location("Bern", "CH"));
    }

    @Test
    void relativeOrNonHttpUrlIsIssue() {
        for (String url : List.of("/jobs/1", "ftp://x/y")) {
            Job job = Job.builder("Dev", URI.create(url), JobType.PERMANENT, "de", LocalDate.of(2026, 12, 1))
                    .location("Bern", "CH").build();
            assertThat(singleIssue(job).reasons()).anyMatch(r -> r.contains("url"));
        }
    }

    @Test
    void missingRequiredFieldsAreIssues() {
        Job job = Job.builder(null, URI.create("https://example.com/jobs/1"), null, "de", null).location("Bern", "CH").build();

        Issue issue = singleIssue(job);
        assertThat(issue.job()).isEqualTo("https://example.com/jobs/1");
        assertThat(issue.reasons()).anyMatch(r -> r.contains("title"))
                .anyMatch(r -> r.contains("jobType"))
                .anyMatch(r -> r.contains("publishedAt"));
    }

    @Test
    void expiredJobIsDroppedSilently() {
        Normalizer.Result result = normalize(builder().applyBefore(LocalDate.of(2026, 12, 16)).build());

        assertThat(result.jobs()).isEmpty();
        assertThat(result.issues()).isEmpty();
    }

    @Test
    void applyBeforeTodayIsKept() {
        assertThat(single(builder().applyBefore(LocalDate.of(2026, 12, 17)).build()).applyBefore())
                .isEqualTo(LocalDate.of(2026, 12, 17));
    }

    @Test
    void duplicateUrlIsIssue() {
        Job first = builder().referenceId("A").build();
        Job second = builder().referenceId("B").build();

        Normalizer.Result result = normalize(first, second);

        assertThat(result.jobs()).containsExactly(first);
        assertThat(result.issues()).singleElement().satisfies(i -> {
            assertThat(i.job()).isEqualTo("B");
            assertThat(i.reasons()).anyMatch(r -> r.contains("duplicate url"));
        });
    }

    @Test
    void nullElementIsIssue() {
        Normalizer.Result result = normalize(valid(), null);

        assertThat(result.jobs()).hasSize(1);
        assertThat(result.issues()).singleElement().satisfies(i -> assertThat(i.job()).isEqualTo("#1"));
    }

    @Test
    void tagsAreCleaned() {
        List<String> tags = new ArrayList<>(List.of(" java ", "Java", "x".repeat(29)));
        for (int i = 0; i < 20; i++) {
            tags.add("t" + i);
        }

        List<String> cleaned = single(builder().tags(tags.toArray(String[]::new)).build()).tags();

        assertThat(cleaned).hasSize(16).startsWith("java", "t0").doesNotContain("Java", "x".repeat(29));
    }

    @Test
    void salaryIsCleaned() {
        Salary swapped = single(builder().salary(new Salary(new BigDecimal("120000"), new BigDecimal("90000"), "chf",
                SalaryInterval.YEARLY)).build()).salary();
        assertThat(swapped).isEqualTo(new Salary(new BigDecimal("90000"), new BigDecimal("120000"), "CHF", SalaryInterval.YEARLY));

        assertThat(single(builder().salary(new Salary(new BigDecimal("-1"), null, "CHF", null)).build()).salary()).isNull();

        Salary unknownCurrency = single(builder().salary(new Salary(new BigDecimal("1"), null, "XYZ", null)).build()).salary();
        assertThat(unknownCurrency.currency()).isNull();
    }

    @Test
    void amountsLoseTrailingZeros() {
        Job job = builder().salary(new Salary(new BigDecimal("70000.00"), null, "CHF", null))
                .workLoad(new WorkLoad(new BigDecimal("80.0"), null)).build();

        Job normalized = single(job);

        assertThat(normalized.salary().min()).isEqualByComparingTo("70000");
        assertThat(normalized.salary().min().scale()).isLessThanOrEqualTo(0);
        assertThat(normalized.workLoad().minPercentage().scale()).isLessThanOrEqualTo(0);
    }

    @Test
    void workLoadIsCleaned() {
        assertThat(single(builder().workLoad(new WorkLoad(new BigDecimal("100"), new BigDecimal("80"))).build()).workLoad())
                .isEqualTo(new WorkLoad(new BigDecimal("80"), new BigDecimal("100")));
        assertThat(single(builder().workLoad(new WorkLoad(new BigDecimal("120"), null)).build()).workLoad()).isNull();
    }

    @Test
    void nonAsciiUrlIsPercentEncoded() {
        Job job = Job.builder("Dev", URI.create("https://acme.example/jobs/zürich"), JobType.PERMANENT, "de",
                LocalDate.of(2026, 12, 1)).location("Bern", "CH").build();

        assertThat(single(job).url().toString()).isEqualTo("https://acme.example/jobs/z%C3%BCrich");
    }

    @Test
    void invalidEmployerUrlIsDropped() {
        assertThat(normalizer.employer(new Employer("Acme", null, null, "www.acme.ch")).url()).isNull();
        assertThat(normalizer.employer(new Employer("Acme", null, null, "https://acme.ch/über uns")).url()).isNull();
        assertThat(normalizer.employer(new Employer("Acme", null, null, "https://acme.ch/über")).url())
                .isEqualTo("https://acme.ch/%C3%BCber");
    }

    @Test
    void datesBeyondFourDigitYearsAreDropped() {
        Job job = builder().applyBefore(LocalDate.MAX).endDate(LocalDate.of(10000, 1, 1)).startDate(LocalDate.MIN).build();

        Job normalized = single(job);

        assertThat(normalized.applyBefore()).isNull();
        assertThat(normalized.endDate()).isNull();
        assertThat(normalized.startDate()).isNull();
    }

    @Test
    void publishedAtBeyondFourDigitYearsIsIssue() {
        Job job = Job.builder("Dev", URI.create("https://example.com/jobs/1"), JobType.PERMANENT, "de", LocalDate.MAX)
                .location("Bern", "CH").build();

        assertThat(singleIssue(job).reasons()).anyMatch(r -> r.contains("publishedAt"));
    }

    @Test
    void duplicateUrlWinnerDoesNotDependOnOrder() {
        Job a = builder().category("A").build();
        Job b = builder().category("B").build();

        assertThat(normalize(a, b).jobs()).isEqualTo(normalize(b, a).jobs());
    }

    @Test
    void employerIsNormalized() {
        Employer employer = normalizer.employer(new Employer(" Acme ", null, "", "https://acme.example"));

        assertThat(employer).isEqualTo(new Employer("Acme", new Location(null, null), null, "https://acme.example"));
    }
}
