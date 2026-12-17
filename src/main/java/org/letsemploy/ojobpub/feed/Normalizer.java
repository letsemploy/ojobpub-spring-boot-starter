package org.letsemploy.ojobpub.feed;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Currency;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.letsemploy.ojobpub.Job;
import org.letsemploy.ojobpub.Location;
import org.letsemploy.ojobpub.Salary;
import org.letsemploy.ojobpub.WorkLoad;
import org.springframework.web.util.HtmlUtils;

/**
 * Enforces the oJobPub schema rules on the jobs an application supplies. Follows the WordPress
 * plugin's {@code Feed\Normalizer}. A job that is still invalid after cleaning becomes an
 * {@link Issue}; it never invalidates the feed.
 */
public final class Normalizer {

    static final int MAX_SHORT_TEXT = 255;
    static final int MAX_DESCRIPTION = 1000;
    static final int MAX_TAG_LENGTH = 28;
    static final int MAX_TAGS = 16;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private static final Pattern SCRIPT_STYLE = Pattern.compile("<(script|style)[^>]*?>.*?</\\1>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Set<String> LANGUAGES = Set.of(Locale.getISOLanguages());
    private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());
    private static final Set<String> CURRENCIES =
            Currency.getAvailableCurrencies().stream().map(Currency::getCurrencyCode).collect(Collectors.toUnmodifiableSet());

    /** Newest first; the full record breaks ties so the duplicate-url winner does not depend on input order. */
    static final Comparator<Job> ORDER = Comparator.comparing(Job::publishedAt).reversed()
            .thenComparing(job -> job.url().toString()).thenComparing(Job::toString);

    /** Jobs that may be published, sorted by {@link #ORDER}, and the ones left out. */
    public record Result(List<Job> jobs, List<Issue> issues) {}

    private final Clock clock;

    public Normalizer(Clock clock) {
        this.clock = clock;
    }

    /** Cleans the employer; {@code location} is never {@code null}. */
    public Employer employer(Employer raw) {
        Location location = raw.location() == null ? null : location(raw.location());
        return new Employer(text(raw.name(), MAX_SHORT_TEXT), location == null ? new Location(null, null) : location,
                emptyToNull(text(raw.industry(), MAX_SHORT_TEXT)), employerUrl(raw.url()));
    }

    /**
     * Cleans the jobs.
     *
     * @param raw          jobs as supplied, may contain {@code null}
     * @param headquarters used for jobs without a location; may be empty
     */
    public Result jobs(List<Job> raw, Location headquarters) {
        LocalDate today = LocalDate.now(clock);
        Location hq = headquarters == null ? null : location(headquarters);
        List<Job> jobs = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        record Candidate(Job clean, String reference) {}
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            Job job = raw.get(i);
            if (job == null) {
                issues.add(new Issue("#" + i, List.of("job is null")));
                continue;
            }
            if (job.applyBefore() != null && job.applyBefore().isBefore(today)) {
                continue; // expired: left out without an issue, as in WordPress
            }
            List<String> errors = new ArrayList<>();
            Job clean = job(job, hq, errors);
            if (errors.isEmpty()) {
                candidates.add(new Candidate(clean, reference(job, i)));
            } else {
                issues.add(new Issue(reference(job, i), List.copyOf(errors)));
            }
        }
        candidates.sort(Comparator.comparing(Candidate::clean, ORDER));
        Set<URI> urls = new HashSet<>();
        for (Candidate candidate : candidates) {
            if (urls.add(candidate.clean().url())) {
                jobs.add(candidate.clean());
            } else {
                issues.add(new Issue(candidate.reference(), List.of("duplicate url")));
            }
        }
        return new Result(List.copyOf(jobs), List.copyOf(issues));
    }

    private Job job(Job raw, Location hq, List<String> errors) {
        String title = text(raw.title(), MAX_SHORT_TEXT);
        if (title.isEmpty()) {
            errors.add("title is missing");
        }
        String language = trim(raw.language()) == null ? "" : raw.language().trim().toLowerCase(Locale.ROOT);
        if (!LANGUAGES.contains(language)) {
            errors.add("language must be an ISO 639-1 code");
        }
        if (date(raw.publishedAt()) == null) {
            errors.add("publishedAt is missing or not a date with a 4-digit year");
        }
        if (raw.jobType() == null) {
            errors.add("jobType is missing");
        }
        Set<Location> locations = new LinkedHashSet<>();
        if (raw.locations() != null) {
            for (Location l : raw.locations()) {
                Location clean = l == null ? null : location(l);
                if (clean != null) {
                    locations.add(clean);
                }
            }
        }
        if (locations.isEmpty() && hq != null) {
            locations.add(hq);
        }
        if (locations.isEmpty()) {
            errors.add("at least one location with city or country is required");
        }
        URI url = httpUrl(raw.url());
        if (url == null) {
            errors.add("url is missing or not an absolute http(s) URL");
        }
        return new Job(title, url, raw.jobType(), language, raw.publishedAt(), List.copyOf(locations),
                emptyToNull(text(raw.description(), MAX_DESCRIPTION)),
                emptyToNull(text(raw.category(), MAX_SHORT_TEXT)),
                emptyToNull(text(raw.referenceId(), MAX_SHORT_TEXT)),
                date(raw.startDate()), date(raw.endDate()), date(raw.applyBefore()), raw.experienceLevel(), raw.workType(),
                workLoad(raw.workLoad()), salary(raw.salary()), tags(raw.tags()));
    }

    private static String reference(Job job, int index) {
        String ref = trim(job.referenceId());
        if (ref != null) {
            return ref;
        }
        if (job.url() != null) {
            return job.url().toString();
        }
        String title = trim(job.title());
        return title != null ? title : "#" + index;
    }

    /**
     * Plain text: strips tags (script and style with their content), decodes entities, collapses
     * whitespace and shortens to {@code max} code points, on a word boundary where possible.
     */
    public static String text(String value, int max) {
        if (value == null) {
            return "";
        }
        String text = SCRIPT_STYLE.matcher(value).replaceAll("");
        text = TAG.matcher(text).replaceAll("");
        text = HtmlUtils.htmlUnescape(text).replace(' ', ' ');
        text = WHITESPACE.matcher(text).replaceAll(" ").trim();
        if (text.codePointCount(0, text.length()) <= max) {
            return text;
        }
        String cut = text.substring(0, text.offsetByCodePoints(0, max - 1));
        int space = cut.lastIndexOf(' ');
        if (space >= 0 && cut.codePointCount(0, space) > max * 0.8) {
            cut = cut.substring(0, space);
        }
        return stripTrailing(cut, " .,;:-") + "…";
    }

    private static String stripTrailing(String value, String chars) {
        int end = value.length();
        while (end > 0 && chars.indexOf(value.charAt(end - 1)) >= 0) {
            end--;
        }
        return value.substring(0, end);
    }

    /** An absolute http(s) URL, percent-encoded to ASCII as RFC 3986 requires, or {@code null}. */
    private static URI httpUrl(URI url) {
        if (url == null || !url.isAbsolute() || url.getHost() == null
                || !("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))) {
            return null;
        }
        return URI.create(url.toASCIIString());
    }

    private static String employerUrl(String value) {
        String trimmed = trim(value);
        if (trimmed == null) {
            return null;
        }
        try {
            URI url = httpUrl(new URI(trimmed));
            return url == null ? null : url.toString();
        } catch (URISyntaxException e) {
            return null;
        }
    }

    /** The schema's full-date has a 4-digit year; others (e.g. {@link LocalDate#MAX}) are treated as absent. */
    private static LocalDate date(LocalDate value) {
        return value == null || value.getYear() < 0 || value.getYear() > 9999 ? null : value;
    }

    /** A location with a valid city or country, or {@code null}. Unknown countries are dropped. */
    private static Location location(Location raw) {
        String city = emptyToNull(text(raw.city(), MAX_SHORT_TEXT));
        String country = trim(raw.country());
        country = country == null ? null : country.toUpperCase(Locale.ROOT);
        if (country != null && !COUNTRIES.contains(country)) {
            country = null;
        }
        return city == null && country == null ? null : new Location(city, country);
    }

    private static Salary salary(Salary raw) {
        if (raw == null) {
            return null;
        }
        BigDecimal min = amount(raw.min(), null);
        BigDecimal max = amount(raw.max(), null);
        if (min == null && max == null) {
            return null; // currency or interval alone carry no information
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            BigDecimal swap = min;
            min = max;
            max = swap;
        }
        String currency = trim(raw.currency());
        currency = currency == null ? null : currency.toUpperCase(Locale.ROOT);
        return new Salary(min, max, CURRENCIES.contains(currency) ? currency : null, raw.interval());
    }

    private static WorkLoad workLoad(WorkLoad raw) {
        if (raw == null) {
            return null;
        }
        BigDecimal min = amount(raw.minPercentage(), HUNDRED);
        BigDecimal max = amount(raw.maxPercentage(), HUNDRED);
        if (min == null && max == null) {
            return null;
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            BigDecimal swap = min;
            min = max;
            max = swap;
        }
        return new WorkLoad(min, max);
    }

    /** A non-negative amount up to {@code limit}, without trailing zeros, or {@code null}. */
    private static BigDecimal amount(BigDecimal value, BigDecimal limit) {
        if (value == null || value.signum() < 0 || (limit != null && value.compareTo(limit) > 0)) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static List<String> tags(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String tag : raw) {
            String clean = text(tag, Integer.MAX_VALUE);
            if (clean.isEmpty() || clean.codePointCount(0, clean.length()) > MAX_TAG_LENGTH) {
                continue; // a truncated tag is meaningless
            }
            if (seen.add(clean.toLowerCase(Locale.ROOT))) {
                out.add(clean);
            }
            if (out.size() == MAX_TAGS) {
                break;
            }
        }
        return List.copyOf(out);
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
