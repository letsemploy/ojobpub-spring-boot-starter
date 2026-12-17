# oJobPub Spring Boot Starter Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Spring Boot starter that serves a schema-valid oJobPub 1.0 feed at `/.well-known/ojobpub.json` from jobs an app supplies through one `JobSource` bean.

**Architecture:** Public typed API (`JobSource`, records, enums) → `Normalizer` (strict schema rules, bad jobs become issues) → `FeedService` (sort, serialize with a private `JsonMapper`, hash, in-memory `lastUpdated`) → `FeedController` (ETag/304, headers, 503). Wired by one auto-configuration bound to `ojobpub.*` properties.

**Tech Stack:** Java 17 (`maven.compiler.release` 17; JDK 25 is installed locally), Maven 3.9, Spring Boot 4.2.0 (BOM import, not parent), Jackson 3 as shipped by Boot (`tools.jackson.databind.*`; annotations stay in `com.fasterxml.jackson.annotation`), JUnit 5, AssertJ, networknt `json-schema-validator` 3.0.9 (test scope).

**Spec:** `docs/superpowers/specs/2026-12-16-ojobpub-spring-boot-starter-design.md`. Reference behaviour: `../wordpress-plugin-ojobpub/includes/Feed/Normalizer.php`. Schema: `../schema/v1/ojobpub.json`.

## Global Constraints

- Coordinates: groupId `org.letsemploy`, artifactId `ojobpub-spring-boot-starter`, version `0.1.0-SNAPSHOT`, package `org.letsemploy.ojobpub`.
- License: Apache-2.0 (`LICENSE` file + POM `<licenses>`).
- Runtime dependencies: only `org.springframework.boot:spring-boot-starter-webmvc` (brings spring-web, Jackson 3). Nothing else at compile scope; no Bean Validation.
- Spring MVC only, no WebFlux, no Spring Security auto-configuration.
- The served document must always validate against the schema. Top level, `employer` and jobs allow no extra properties.
- `version` is the string `"1.0"`; `lastUpdated` is ISO-8601 UTC with second precision and `Z` (`2026-12-17T10:15:30Z`); dates are `yyyy-MM-dd`; whole numbers are written without a fraction (`70000`, not `70000.0` or `7E+4`).
- Empty `employer.location` → `{}`; empty job list → `"jobs": []`; absent optional fields are omitted.
- Limits (from schema): title/category/referenceId/industry/employer name 255, description 1000, tag 28, tags 16, locations ≥ 1, workLoad 0..100, salary ≥ 0.
- Headers: `Content-Type: application/json`, `Access-Control-Allow-Origin: *`, `Cache-Control: public, max-age=900`, `ETag`, `Last-Modified`.
- No feed cache. `JobSource` is called on every request.
- `JobSource` throws, returns `null`, or returns ≥ 1 job of which none survives normalization → HTTP 503, never an empty feed. An empty list → valid feed with `"jobs": []`.
- Commands: `mvn -q verify` (everything), `mvn test -Dtest=NormalizerTest#descriptionIsTruncated` (one test).

## Review Focus

1. **The app's own Jackson settings** (e.g. `spring.jackson.property-naming-strategy=SNAKE_CASE`) must not change the feed: keys stay camelCase. Test in Task 4.
2. **`JobSource` returns `null` or a list containing `null`**: `null` list → 503; `null` element → issue, other jobs served. Tests in Tasks 2 and 3.
3. **Same jobs in a different order** from the source must give the same ETag and `lastUpdated`. Test in Task 3.
4. **Weak ETag from a proxy** (nginx gzip turns `"abc"` into `W/"abc"`) in `If-None-Match` must still give 304. Test in Task 4.
5. **Emoji or other surrogate pairs at the 1000-character cut** must not be split; count code points, not `char`s. Test in Task 2.

---

### Task 1: Project scaffold and public API

**Files:**
- Create: `pom.xml`, `LICENSE` (Apache-2.0 full text), `.gitignore` (`target/`, `.idea/`, `*.iml`)
- Create in `src/main/java/org/letsemploy/ojobpub/`: `JobSource.java`, `Job.java`, `Location.java`, `WorkLoad.java`, `Salary.java`, `JobType.java`, `ExperienceLevel.java`, `WorkType.java`, `SalaryInterval.java`
- Test: `src/test/java/org/letsemploy/ojobpub/JobTest.java`

**Interfaces:**
- Produces (all public, package `org.letsemploy.ojobpub`):
  - `@FunctionalInterface interface JobSource { List<Job> jobs(); }`
  - `record Location(String city, String country)`
  - `record WorkLoad(BigDecimal minPercentage, BigDecimal maxPercentage)`
  - `record Salary(BigDecimal min, BigDecimal max, String currency, SalaryInterval interval)`
  - `record Job(String title, URI url, JobType jobType, String language, LocalDate publishedAt, List<Location> locations, String description, String category, String referenceId, LocalDate startDate, LocalDate endDate, LocalDate applyBefore, ExperienceLevel experienceLevel, WorkType workType, WorkLoad workLoad, Salary salary, List<String> tags)`
  - `static Job.Builder Job.builder(String title, URI url, JobType jobType, String language, LocalDate publishedAt)`; `Job.Builder` has fluent setters named after each optional component, plus `location(String city, String country)` (appends), `tags(String... tags)`, and `Job build()`. `locations` and `tags` default to empty lists, never `null`.
  - Enums with `@JsonValue String value()`: `JobType` (`permanent`, `contract`, `internship`, `apprenticeship`, `temporary`, `volunteer`, `freelance`), `ExperienceLevel` (`junior`, `mid`, `senior`, `lead`, `manager`, `director`, `executive`), `WorkType` (`REMOTE`→`remote`, `ON_SITE`→`on-site`, `HYBRID`→`hybrid`), `SalaryInterval` (`hourly`, `daily`, `weekly`, `monthly`, `yearly`).

- [ ] **Step 1: `git init`, write `pom.xml`, `LICENSE` and `.gitignore`.** The POM imports `org.springframework.boot:spring-boot-dependencies:4.2.0` as a BOM. Dependencies: `spring-boot-starter-webmvc` (compile), `spring-boot-starter-webmvc-test` (test), `com.networknt:json-schema-validator:3.0.9` (test). Also set `maven.compiler.release=17`, `<parameters>` on (constructor binding/MVC need it) and `<licenses>` with Apache-2.0.

- [ ] **Step 2: Write failing tests in `JobTest`.**
  - `builderSetsRequiredAndOptionalFields`: `Job.builder("Dev", URI.create("https://example.com/j/1"), JobType.PERMANENT, "de", LocalDate.of(2026,12,1)).location("Bern","CH").tags("java","spring").workType(WorkType.ON_SITE).build()` → `locations()` equals `List.of(new Location("Bern","CH"))`, `tags()` equals `List.of("java","spring")`, `workType()` is `ON_SITE`, `salary()` is `null`.
  - `builderDefaultsListsToEmpty`: a job built without location/tags → `locations()` and `tags()` are empty, not `null`.
  - `enumsCarryJsonValues`: `WorkType.ON_SITE.value()` is `"on-site"`, `JobType.APPRENTICESHIP.value()` is `"apprenticeship"`, `SalaryInterval.YEARLY.value()` is `"yearly"`.

- [ ] **Step 3: Run `mvn test -Dtest=JobTest`.** Expected: compilation failure (types missing).

- [ ] **Step 4: Implement the API types listed under Interfaces.** Records do no validation. The builder copies lists (`List.copyOf` at `build()`).

- [ ] **Step 5: Run `mvn test -Dtest=JobTest`.** Expected: 3 tests pass.

- [ ] **Step 6: Commit.**
```bash
git add .gitignore LICENSE pom.xml src docs
git commit -m "feat: project scaffold and public job API"
```

---

### Task 2: Normalizer

**Files:**
- Create in `src/main/java/org/letsemploy/ojobpub/feed/`: `Normalizer.java`, `Issue.java`, `Employer.java`
- Test: `src/test/java/org/letsemploy/ojobpub/feed/NormalizerTest.java`

**Interfaces:**
- Consumes: Task 1 types.
- Produces (public, package `org.letsemploy.ojobpub.feed`):
  - `record Employer(String name, Location location, String industry, String url)`
  - `record Issue(String job, List<String> reasons)`. `job` is the `referenceId`, else the `url`, else the `title`, else `"#<index>"`.
  - `final class Normalizer` with constructor `Normalizer(Clock clock)` and:
    - `Employer employer(Employer raw)`: applies the text and location rules. `location` is never `null` (an empty `Location(null, null)` instead).
    - `Result jobs(List<Job> raw, Location headquarters)` with nested `record Result(List<Job> jobs, List<Issue> issues)`. It returns normalized `Job`s in input order.
    - `static String text(String value, int max)`

- [ ] **Step 1: Write failing tests in `NormalizerTest`** (clock fixed at `2026-12-17T10:00:00Z`, zone `Europe/Zurich`; a `valid()` helper builds a job that passes):
  - `validJobPassesUnchanged`: one valid job → `jobs()` has 1, `issues()` empty.
  - `textStripsScriptStyleAndTags`: `text("<p>Hi <b>there</b></p><script>alert(1)</script><style>p{}</style>", 1000)` is `"Hi there"`.
  - `textDecodesEntitiesAndCollapsesWhitespace`: `text("Caf&eacute; &amp;\n\n  Bar&nbsp;", 1000)` is `"Café & Bar"`.
  - `descriptionIsTruncatedAtWordBoundary`: a 1200-char description of repeated `"word "` → length ≤ 1000 code points, ends with `"…"`, and the character before `…` is not a space.
  - `truncationDoesNotSplitSurrogatePairs`: 999 × `"a"` followed by `"😀😀"` → valid UTF-16 (no lone surrogate, checked with `Character.isSurrogate` on the last two chars before `…`) and ≤ 1000 code points.
  - `titleOver255IsTruncated`: 300 chars → 255 code points.
  - `blankOptionalStringsAreDropped`: `category("  ")` → `category()` is `null`.
  - `languageIsLowercasedAndChecked`: `"DE"` → `"de"`; `"xx"` → issue with reason containing `"language"`.
  - `countryIsUppercasedOrDropped`: `location("Bern","ch")` → `Location("Bern","CH")`; `location("Bern","Schweiz")` → `Location("Bern", null)`; `location(null,"ZZ")` → location dropped.
  - `jobWithoutLocationGetsHeadquarters`: no locations, HQ `Location("Zürich","CH")` → `locations()` is `[Location("Zürich","CH")]`.
  - `jobWithoutLocationAndHeadquartersIsIssue`: HQ `Location(null,null)` → issue with reason containing `"location"`.
  - `duplicateLocationsAreMerged`: `location("Bern","CH")` twice → one location.
  - `relativeOrNonHttpUrlIsIssue`: `URI.create("/jobs/1")` and `URI.create("ftp://x/y")` → issue with reason containing `"url"`.
  - `missingRequiredFieldsAreIssues`: `title` `null`, `jobType` `null`, `publishedAt` `null` → one issue listing all three reasons.
  - `expiredJobIsDroppedSilently`: `applyBefore` 2026-12-16 → neither in `jobs()` nor `issues()`.
  - `applyBeforeTodayIsKept`: `applyBefore` 2026-12-17 → kept.
  - `duplicateUrlIsIssue`: two valid jobs with the same url → the first is kept, the second is an issue with reason containing `"duplicate url"`.
  - `nullElementIsIssue`: `Arrays.asList(valid(), null)` → 1 job, 1 issue with `job` `"#1"`.
  - `tagsAreCleaned`: `tags(" java ","Java","x".repeat(29),"a","b",…)` (20 distinct short tags) → trimmed, case-insensitive de-duplicated (`"java"` kept once, first spelling wins), the 29-char tag dropped, at most 16 kept.
  - `salaryIsCleaned`: `Salary(120000, 90000, "chf", YEARLY)` → `Salary(90000, 120000, "CHF", YEARLY)`. `Salary(-1, null, "CHF", null)` → `salary()` `null` (negative dropped, currency alone carries nothing). Currency `"XYZ"` (not in `java.util.Currency`) → currency `null`.
  - `amountsLoseTrailingZeros`: `Salary(new BigDecimal("70000.00"), …)` → `min()` equals `new BigDecimal("70000")` by `compareTo` and `scale()` ≤ 0 (normalizer calls `stripTrailingZeros()` on salary and workLoad amounts).
  - `workLoadIsCleaned`: `WorkLoad(100, 80)` → `WorkLoad(80, 100)`; `WorkLoad(120, null)` → `workLoad()` `null`.
  - `employerIsNormalized`: `employer(new Employer(" Acme ", null, "", "https://acme.example"))` → `name` `"Acme"`, `location` `Location(null,null)`, `industry` `null`.

- [ ] **Step 2: Run `mvn test -Dtest=NormalizerTest`.** Expected: compilation failure.

- [ ] **Step 3: Implement `Normalizer`, `Issue`, `Employer`.**
  - `text()` follows `Normalizer::text` in the WordPress plugin: remove `<script>`/`<style>` with their content (regex, case-insensitive, dotall), strip remaining tags (`<[^>]*>`), decode entities with `org.springframework.web.util.HtmlUtils.htmlUnescape`, turn ` ` into a space, collapse `\s+`, trim. If the result is over `max` code points: cut to `max - 1` code points, then back to the last space if that space lies beyond 80 % of `max`, strip trailing `" .,;:-"`, and append `"…"`.
  - Language check: `Set.of(Locale.getISOLanguages())`. Country check: `Set.of(Locale.getISOCountries())`. Currency check: `Currency.getAvailableCurrencies()`.
  - "Today" is `LocalDate.now(clock)`.
  - Required-field reasons (exact strings, the tests match substrings): `"title is missing"`, `"language must be an ISO 639-1 code"`, `"publishedAt is missing"`, `"jobType is missing"`, `"at least one location with city or country is required"`, `"url is missing or not an absolute http(s) URL"`, `"duplicate url"`.

- [ ] **Step 4: Run `mvn test -Dtest=NormalizerTest`.** Expected: all pass.

- [ ] **Step 5: Commit** `"feat: normalizer enforcing the oJobPub schema rules"`.

---

### Task 3: Feed service (serialization, hash, `lastUpdated`)

**Files:**
- Create in `src/main/java/org/letsemploy/ojobpub/feed/`: `FeedService.java`, `Feed.java`, `FeedUnavailableException.java`
- Create: `src/test/resources/ojobpub.schema.json` (a copy of `../schema/v1/ojobpub.json`)
- Test: `src/test/java/org/letsemploy/ojobpub/SchemaAssert.java`, `src/test/java/org/letsemploy/ojobpub/feed/FeedServiceTest.java`

**Interfaces:**
- Consumes: `Normalizer`, `Employer`, `Issue` (Task 2), `JobSource`, `Job` (Task 1).
- Produces:
  - `record Feed(byte[] json, String etag, Instant lastUpdated)`. `etag` is unquoted lowercase hex (first 32 chars of the SHA-256).
  - `class FeedUnavailableException extends RuntimeException`
  - `final class FeedService` with constructor `FeedService(JobSource source, Normalizer normalizer, Employer employer, Clock clock)` (it normalizes `employer` once in the constructor) and `Feed build()`, which throws `FeedUnavailableException`.
  - Test helper `SchemaAssert.assertValid(byte[] json)`: loads `../schema/v1/ojobpub.json` if that file exists, else the classpath copy. Format assertions (`date`, `date-time`, `uri`) must be **enabled**; networknt treats `format` as annotation-only under 2020-12 by default.

- [ ] **Step 1: Write failing tests in `FeedServiceTest`** (a mutable clock starting at `2026-12-17T10:00:00.123Z`; a `JobSource` backed by a mutable list; parse output with a plain `JsonMapper` for assertions):
  - `documentHasExactShape`: one fully populated job → `SchemaAssert.assertValid`. Then `version` is `"1.0"`, `lastUpdated` is `"2026-12-17T10:00:00Z"`, `salary.min` is the integer node `70000` (input `new BigDecimal("70000.00")`), `workLoad.minPercentage` is the integer `80` (input `new BigDecimal("80.0")`), `workType` is `"on-site"` and `publishedAt` is `"2026-12-01"`. There are no `null` values anywhere.
  - `emptyJobListIsValidFeed`: source returns `List.of()`, employer without location → `"jobs": []` and `"employer":{"name":"Acme","location":{}}` present; `SchemaAssert.assertValid`.
  - `jobsAreSortedByPublishedAtDescThenUrl`: three jobs → expected order.
  - `sameContentKeepsEtagAndLastUpdated`: build, advance the clock 1 h, shuffle the source list, build → same `etag`, same `lastUpdated`.
  - `changedContentBumpsLastUpdated`: build, advance 1 h, change a title, build → new `etag`, `lastUpdated` is `2026-12-17T11:00:00Z`.
  - `sourceExceptionIsUnavailable`: source throws `IllegalStateException` → `FeedUnavailableException`.
  - `nullListIsUnavailable`: source returns `null` → `FeedUnavailableException`.
  - `allJobsInvalidIsUnavailable`: source returns 2 jobs with language `"xx"` → `FeedUnavailableException`.
  - `someJobsInvalidStillServes`: one valid, one invalid → feed with 1 job.

- [ ] **Step 2: Run `mvn test -Dtest=FeedServiceTest`.** Expected: compilation failure.

- [ ] **Step 3: Implement.**
  - Private `JsonMapper` (Jackson 3 builder). Default inclusion `NON_EMPTY`. `StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN` is on (amounts arrive already stripped of trailing zeros by the normalizer). LocalDate is written as an ISO string.
  - A private record for the document: `version`, `lastUpdated` (pre-formatted `String`), `employer`, `jobs`. `jobs` and `employer.location` are annotated `@JsonInclude(ALWAYS)` so that empty values are still written.
  - Hash: SHA-256 over the JSON of `employer` + sorted `jobs` (without `lastUpdated`).
  - State: `(hash, Instant)` in one `volatile` field, replaced atomically. The first build sets it to `clock.instant()` truncated to seconds.
  - Issues are logged with SLF4J at WARN, only when the list of issues differs from the previous build's.

- [ ] **Step 4: Run `mvn test -Dtest=FeedServiceTest`.** Expected: all pass.

- [ ] **Step 5: Commit** `"feat: feed service with stable lastUpdated and ETag"`.

---

### Task 4: Properties, auto-configuration, endpoint

**Files:**
- Create in `src/main/java/org/letsemploy/ojobpub/autoconfigure/`: `OJobPubProperties.java`, `OJobPubAutoConfiguration.java`
- Create: `src/main/java/org/letsemploy/ojobpub/feed/FeedController.java`
- Create: `src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` (one line: `org.letsemploy.ojobpub.autoconfigure.OJobPubAutoConfiguration`)
- Test: `src/test/java/org/letsemploy/ojobpub/autoconfigure/OJobPubAutoConfigurationTest.java`, `src/test/java/org/letsemploy/ojobpub/feed/FeedControllerTest.java`

**Interfaces:**
- Consumes: `FeedService`, `Feed`, `FeedUnavailableException`, `Normalizer`, `Employer` (Tasks 2–3).
- Produces:
  - `@ConfigurationProperties("ojobpub") public class OJobPubProperties implements org.springframework.validation.Validator`, a mutable JavaBean (the binder only uses a self-`Validator` on JavaBean targets, not on constructor-bound ones). It has `boolean enabled = true` and nested `Employer employer` with `name`, `industry`, `url` and a nested `Location location` (`city`, `country`). `validate` rejects a blank `employer.name` with the message `"ojobpub.employer.name must be set"`, as well as a name over 255 chars.
  - `@AutoConfiguration @ConditionalOnWebApplication(type = SERVLET) @ConditionalOnBean(JobSource.class) @ConditionalOnBooleanProperty(name = "ojobpub.enabled", matchIfMissing = true) @EnableConfigurationProperties(OJobPubProperties.class)`, with `@ConditionalOnMissingBean` beans `Normalizer` (with `Clock.systemDefaultZone()`), `FeedService` and `FeedController`.
  - `@RestController public class FeedController(FeedService)` with `@GetMapping("/.well-known/ojobpub.json") ResponseEntity<byte[]> feed(WebRequest request)` and `@ExceptionHandler(FeedUnavailableException.class) ResponseEntity<Void> unavailable()` (503, no body).

- [ ] **Step 1: Write failing tests.**
  - `OJobPubAutoConfigurationTest` (`WebApplicationContextRunner` with `AutoConfigurations.of(OJobPubAutoConfiguration.class)`):
    - `backsOffWithoutJobSource`: no `FeedController` bean.
    - `backsOffWhenDisabled`: `ojobpub.enabled=false` with a `JobSource` → no `FeedController`.
    - `failsWithoutEmployerName`: `JobSource` present, no name → `context.getStartupFailure()` message chain contains `"ojobpub.employer.name must be set"`.
    - `failsWithTwoJobSources`: two `JobSource` beans → startup failure mentioning `JobSource`.
    - `userBeanWins`: a user `FeedController` bean replaces the default.
  - `FeedControllerTest` (`@SpringBootTest` + MockMvc, a test `@Configuration` with `@EnableAutoConfiguration`, a mutable `JobSource` bean, `ojobpub.employer.name=Acme`, `ojobpub.employer.location.country=CH`, `spring.jackson.property-naming-strategy=SNAKE_CASE`):
    - `servesFeed`: GET → 200, `Content-Type` `application/json`, `Access-Control-Allow-Origin: *`, `Cache-Control: public, max-age=900`, `ETag` and `Last-Modified` present. The body passes `SchemaAssert.assertValid` and contains the key `"lastUpdated"` (no snake_case leak).
    - `headHasNoBody`: HEAD → 200, same `ETag`, empty body.
    - `ifNoneMatchGives304`: second GET with the first `ETag` → 304.
    - `weakIfNoneMatchGives304`: `If-None-Match: W/` + the first `ETag` → 304.
    - `sourceFailureGives503`: the source throws → 503, empty body.

- [ ] **Step 2: Run `mvn test -Dtest='OJobPubAutoConfigurationTest,FeedControllerTest'`.** Expected: compilation failure.

- [ ] **Step 3: Implement properties, auto-configuration, controller and the imports file.**
  - The `FeedService` bean maps the properties' employer to `feed.Employer`; an empty `url` becomes `null`.
  - Controller: `if (request.checkNotModified(feed.etag(), feed.lastUpdated().toEpochMilli())) return null;`. Otherwise it returns 200 with the headers from Global Constraints and `json()` as the body.

- [ ] **Step 4: Run `mvn -q verify`.** Expected: all tests across all tasks pass.

- [ ] **Step 5: Commit** `"feat: auto-configured /.well-known/ojobpub.json endpoint"`.

---

### Task 5: README

**Files:**
- Create: `README.md`

- [ ] **Step 1: Write `README.md`** with these sections, in English:
  - What it is (link to the spec and to https://docs.letsemploy.org/ojobpub/specification/).
  - Install: Maven dependency snippet.
  - Properties: the table from the spec.
  - A `JobSource` example: the repository → `Job.builder(...)` snippet from the spec.
  - Rules the starter applies: the normalizer list in short, issues logged at WARN, expired jobs dropped.
  - HTTP behaviour: headers, 304, and 503 with its three causes.
  - Spring Security: a `SecurityFilterChain` snippet with `requestMatchers("/.well-known/ojobpub.json").permitAll()`.
  - Caveats: `lastUpdated` is in-memory (it bumps once on restart and can differ between instances); the ETag is content-based and therefore stable; there is no cache (cache inside `JobSource` if it is expensive); the path is relative to `server.servlet.context-path`, so with a context path, reverse-proxy or redirect from the apex domain (link to the docs' "Serve the Feed" page).
  - Development: `mvn verify`; the schema is taken from `../schema` when it is cloned next to this repo.

- [ ] **Step 2: Check every property name, class name and header in the README against the code** (`grep` for each). Then run `mvn -q verify`. Expected: pass.

- [ ] **Step 3: Commit** `"docs: README"`.
