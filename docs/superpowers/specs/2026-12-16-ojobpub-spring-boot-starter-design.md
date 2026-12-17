# oJobPub Spring Boot Starter: Design

Date: 2026-12-16. Status: approved 2026-12-17.

## Intent

A general-purpose library for any Spring Boot application that wants to publish its job openings as an oJobPub 1.0 feed. The app adds one dependency, a few properties and one bean that returns its jobs; the starter serves a schema-valid feed at `/.well-known/ojobpub.json`. The app never has to know the schema's rules, HTTP caching details or how `lastUpdated` must behave.

It is the Java counterpart of `../wordpress-plugin-ojobpub` (reference implementation) and `../typo3-ojobpub`. Unlike those, a Spring Boot app has no job data model of its own the starter could read, so the app always supplies the jobs.

Format: `../schema/v1/ojobpub.json` (JSON Schema 2020-12) and `../docs/docs/ojobpub/specification.md`.

## Goals

- Minimal setup: dependency + `ojobpub.employer.*` properties + one `JobSource` bean → valid feed.
- Typed API (records, enums) so most mistakes fail at compile time.
- The served document is always schema-valid. A single bad job is left out and logged; it never breaks the feed.
- Same feed semantics as the WordPress/TYPO3 implementations where they apply (description cleanup, expired jobs dropped, stable `lastUpdated`, ETag/304, CORS).

## Non-goals

- No job storage, admin UI, JPA entities or annotations on app entities.
- No WebFlux support (Spring MVC only).
- No Spring Security auto-configuration (documented in README instead).
- No static file export, no Actuator endpoint, no self-test against the apex domain.
- No Maven Central release pipeline yet.
- No "sloppy" parsing of free-form input (`90'000`, `85k`, `full-time`, country names): the typed API makes that the app's job.

## Anti-goals

- A feed that is invalid against the schema, ever.
- Requiring the app to reimplement HTTP caching or `lastUpdated` tracking.
- Magic that silently picks up data the app did not hand over.

## Constraints

- Spring Boot 4.x, Java 17+, Maven. Boot 4 ships Jackson 3 (`tools.jackson.*`); use what Boot provides, no extra JSON library.
- Single artifact `ojobpub-spring-boot-starter` (auto-configuration and starter in one, as allowed for third-party starters), registered via `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
- License: Apache-2.0 (owner, 2026-12-17); `LICENSE` file and POM `<licenses>`.
- Coordinates (my call): groupId `org.letsemploy`, package `org.letsemploy.ojobpub`.
- Runtime dependencies: only `spring-boot-starter-webmvc` (or whatever Boot 4 names the MVC starter) and Boot's Jackson. Test-only: JUnit, Spring Boot test, a JSON Schema 2020-12 validator.

## Approaches considered

| Approach | Trade-off |
| --- | --- |
| **A) `JobSource` bean + typed records (chosen)** | App maps its data onto records once; starter owns endpoint, validation, HTTP. Same pattern as the PHP sources, but typed. |
| B) Model classes + Jackson only, app writes the controller | Least starter code, but every app reimplements ETag, `lastUpdated` and validation. Defeats the purpose. |
| C) Annotations on the app's JPA entities | Feels magic, but fragile with lazy loading, relations (locations), translations; ties the starter to JPA. |

Picked: A (user, 2026-12-16).

## Design

### Public API (`org.letsemploy.ojobpub`)

```java
@FunctionalInterface
public interface JobSource {
    List<Job> jobs();
}
```

Records mirroring the schema, field names = oJobPub names:

- `Job(String title, URI url, JobType jobType, String language, LocalDate publishedAt, List<Location> locations, String description, String category, String referenceId, LocalDate startDate, LocalDate endDate, LocalDate applyBefore, ExperienceLevel experienceLevel, WorkType workType, WorkLoad workLoad, Salary salary, List<String> tags)` with a builder: `Job.builder(title, url, jobType, language, publishedAt)` for the required fields (locations may fall back to the employer HQ), setters for the rest. No default for `publishedAt`: a "today" default would change the hash, `lastUpdated` and ETag every day (my call, matches WordPress/TYPO3, which make a missing `publishedAt` an issue).
- `Location(String city, String country)`
- `WorkLoad(BigDecimal minPercentage, BigDecimal maxPercentage)`
- `Salary(BigDecimal min, BigDecimal max, String currency, SalaryInterval interval)`
- Enums `JobType`, `ExperienceLevel`, `WorkType`, `SalaryInterval`, each carrying its JSON value (`ON_SITE` → `"on-site"`).

Records do no validation themselves (they are the "sloppy adapter" side); the normalizer is strict.

### Properties (`ojobpub.*`)

| Property | Required | Notes |
| --- | --- | --- |
| `ojobpub.employer.name` | yes | 1..255 |
| `ojobpub.employer.location.city` | no | |
| `ojobpub.employer.location.country` | no | ISO 3166-1 alpha-2 |
| `ojobpub.employer.industry` | no | |
| `ojobpub.employer.url` | no | |
| `ojobpub.enabled` | no | default `true` |

Bound with `@ConfigurationProperties`. The properties class validates itself (implements Spring's `Validator`), because `@Validated` needs a Bean Validation implementation that Spring MVC does not bring; a missing employer name fails startup with a clear message (my call).

### Auto-configuration

Active when: servlet web app, a `JobSource` bean exists, `ojobpub.enabled` is not `false`. Registers the normalizer, the feed service and the controller. Every bean is `@ConditionalOnMissingBean` so apps can replace it.

### Normalizer (the strict side)

Port of the rules in `../wordpress-plugin-ojobpub/includes/Feed/Normalizer.php` that still apply with typed input:

- Strings: trim; blank → absent.
- `description`: strip HTML (remove `<script>`/`<style>` with contents, then tags), decode entities, collapse whitespace, truncate to 1000 chars at a word boundary.
- `title`, `category`, `referenceId`, `industry`: max 255, truncated.
- `language`: lower-cased, must be an ISO 639-1 code (`Locale.getISOLanguages()`).
- `country`: upper-cased, must be in `Locale.getISOCountries()`, otherwise dropped from the location.
- `currency`: upper-cased, must be a known `java.util.Currency`, otherwise salary currency dropped.
- `workLoad` percentages outside 0..100 dropped (as in WordPress); salary amounts ≥ 0; min/max swapped if reversed (same as WordPress).
- `tags`: trimmed, de-duplicated, tags over 28 chars dropped, max 16 kept.
- `url`: must be absolute `http`/`https`.
- Job without locations → employer's headquarters; without both → issue.
- `applyBefore` before today → job dropped (not an issue).
- Missing required field → issue. Second job with the same `url` → issue.

A job that is still invalid becomes an `Issue(referenceId or url or title, reason)`. Issues are logged at WARN when the build that produced them differs from the previous one (so a crawler hitting the endpoint does not spam the log).

### Feed service

- Builds the document on every request: calls `JobSource.jobs()`, normalizes, sorts jobs (by `publishedAt` desc, then `url`), computes a SHA-256 hash over employer + jobs.
- `lastUpdated`: kept in memory as (hash, timestamp). If the hash changes, timestamp = now (UTC, second precision). Shortcut: in-memory per instance, so a restart bumps `lastUpdated` once and multiple instances may report different values; upgrade path is a pluggable state store if that matters.
- No caching: the feed is fetched rarely; apps whose `JobSource` is expensive cache inside it.
- If `JobSource` throws: 503, logged, never an empty feed (an empty feed would tell consumers all jobs are gone).
- If `JobSource` returns at least one job but every one fails normalization (e.g. a mapping bug): 503, issues logged (owner, 2026-12-17). An empty list from `JobSource` is a valid empty feed.

### Endpoint

`GET /.well-known/ojobpub.json` (HEAD comes free with Spring MVC):

- `Content-Type: application/json`, `Access-Control-Allow-Origin: *`, `Cache-Control: public, max-age=900` (as in WordPress/TYPO3), `ETag` from the hash, `Last-Modified` from `lastUpdated`.
- `If-None-Match` / `If-Modified-Since` → 304 (Spring's `WebRequest.checkNotModified`).
- JSON: empty `employer.location` → `{}`, absent optional fields omitted (`NON_NULL`/`NON_EMPTY` on the document DTO only, not the app's global ObjectMapper), `version` the string `"1.0"`, whole numbers as integers, dates as `yyyy-MM-dd`, `lastUpdated` ISO-8601 with `Z`.

### Tests

- Unit tests for the normalizer, one per rule, reusing the WordPress test cases where they map.
- An integration test (`@SpringBootTest` + MockMvc) for the endpoint: headers, 304, 503, disabled.
- Every generated document in tests is validated against `../schema/v1/ojobpub.json` if that sibling repo is present (as in the PHP repos), otherwise against a copy in `src/test/resources`.

### Docs

`README.md`: install, properties, `JobSource` example, Spring Security `permitAll` snippet, the `lastUpdated` multi-instance caveat, serving behind a proxy (link to `docs/publishing/serve.md`).

## Left to the builder

- Exact Boot 4 starter name for MVC and the Jackson 3 annotations/APIs.
- Choice of test JSON Schema validator.
- Internal class layout beyond the public API above.
- Serialize with a private `JsonMapper`, so the app's global Jackson settings cannot break the schema.
- One `JobSource` bean expected; several → fail startup with a clear message.
