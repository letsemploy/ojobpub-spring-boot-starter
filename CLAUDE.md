# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

This is a Spring Boot starter (`org.letsemploy:ojobpub-spring-boot-starter`, Apache-2.0) that serves an oJobPub 1.0 feed at `/.well-known/ojobpub.json`. The application provides the jobs through one `JobSource` bean, and the starter turns them into a schema-valid document.
- It targets Spring Boot 4.2 (Spring MVC only, Jackson 3) and is compiled with `release` 17.
- The format is defined by `../schema/v1/ojobpub.json` (sibling repo, JSON Schema 2020-12) and `../docs/docs/ojobpub/specification.md`.
- `../wordpress-plugin-ojobpub` is the reference implementation, and `../typo3-ojobpub` is a port of it. When behaviour is unclear, do what their `Feed\Normalizer` does.
- The design and the original plan are in `docs/superpowers/`.

## Commands

```sh
mvn verify                                                    # all tests
mvn test -Dtest=NormalizerTest                                # one class
mvn test -Dtest=NormalizerTest#descriptionIsTruncatedAtWordBoundary   # one method
```

- **Plugin versions:** the compiler and Surefire plugins are pinned in `pom.xml`. Spring Boot is imported as a BOM, not as a parent, so it manages no plugin versions, and the system Maven would otherwise use Surefire 2.17, which silently runs no JUnit 5 tests.
- **CI:** `.github/workflows/ci.yml` runs `mvn -B verify` on Java 17 and 25.
- **Release:** a tag `vX.Y.Z` runs `.github/workflows/release.yml`. It reuses `ci.yml` through `workflow_call`, refuses other tag formats, sets the version from the tag with `versions:set` (the POM stays at `0.1.0-SNAPSHOT`), and runs `mvn -Prelease deploy`. The `release` profile adds sources, javadoc and GPG signing, and publishes through `central-publishing-maven-plugin` with `autoPublish`. Central releases are permanent. Secrets live in the GitHub environment `maven-central`. `mvn -Prelease verify` builds a release locally and needs a GPG key.
- **Renovate:** `renovate.json` groups minor and patch updates into one weekly PR and auto-merges it once CI passes.

## Architecture

**Data flow:** `JobSource.jobs()` → `feed.Normalizer` → `feed.FeedService` → `feed.FeedController` (wired by `autoconfigure.OJobPubAutoConfiguration`). Each stage:
- **`JobSource.jobs()`** returns the app's jobs as typed records (`Job`, built with `Job.builder(title, url, jobType, language, publishedAt)`).
- **`feed.Normalizer`** enforces the schema rules, sorts the jobs, and turns invalid ones into `Issue`s.
- **`feed.FeedService`** serializes, hashes and tracks `lastUpdated`.
- **`feed.FeedController`** handles HTTP.

- **The public API is the root package:** `JobSource`, the records `Job`, `Location`, `WorkLoad` and `Salary`, and the enums, whose `@JsonValue` gives the schema value, e.g. `ON_SITE` → `on-site`. The records do no validation.

- **The normalizer is strict, and that is the only place schema rules live.** It:
  - strips HTML (removing `<script>`/`<style>` together with their content) and decodes entities with `HtmlUtils`;
  - shortens text on a word boundary, counting code points rather than `char`s;
  - percent-encodes URLs to ASCII and requires absolute http(s);
  - checks ISO codes against `Locale`/`Currency`;
  - drops dates outside the years 0000–9999 (e.g. `LocalDate.MAX`) and jobs whose `applyBefore` has passed;
  - falls back to the employer's headquarters when a job has no location.

  A job that is still invalid becomes an `Issue`, which is logged at WARN once per distinct set. It never breaks the feed. The normalizer also sorts the jobs (`Normalizer.ORDER`, with the record's `toString()` as the last tie-break) *before* removing duplicate URLs, so which duplicate wins does not depend on the source's order. Otherwise the ETag would flip from one request to the next.

- **`FeedService` has its own private `JsonMapper`**, and the controller returns `byte[]`, so the application's Jackson settings can never reach the document. The mapper is configured as follows:
  - inclusion is `NON_EMPTY`;
  - `jobs` and `employer.location` are annotated `ALWAYS`, so they are written as `[]` and `{}`;
  - `WRITE_BIGDECIMAL_AS_PLAIN` is on, and the normalizer strips trailing zeros, so `70000.00` is written as `70000`.

  The hash is SHA-256 over employer + jobs and serves as the ETag. `lastUpdated` changes only when the hash does. It is kept in memory, which is a documented shortcut: a restart bumps it once.

- **503, never an empty feed**, in three cases: `JobSource` throws (also while the list is being read, e.g. a lazy Hibernate collection), it returns `null`, or it returns jobs of which none is valid. An empty list from `JobSource` is a valid feed with `"jobs": []`.

- **The endpoint is a `RouterFunction` bean (`ojobpubRouterFunction`), not a `@RestController`.** As a controller, an application whose component scan covers `org.letsemploy` would pick it up while ignoring the auto-configuration's conditions. The route lists HEAD explicitly, because functional GET routes do not match HEAD. ETag, Last-Modified and the 304 responses (including weak ETags and If-Modified-Since) come from `ServerResponse`. Headers: `Cache-Control: public, max-age=900` (written as a literal string) and `Access-Control-Allow-Origin: *`.

- **Auto-configuration:** active for servlet apps when a `JobSource` bean exists and `ojobpub.enabled` is not `false`. Every bean is `@ConditionalOnMissingBean`. `OJobPubProperties` is a mutable JavaBean that implements Spring's `Validator` itself: the starter brings no Bean Validation, and the binder only uses a self-validating target with JavaBean binding. It validates the employer name *after* `Normalizer.text()`. Two `JobSource` beans make startup fail.

## Tests

- **Schema validation:** `SchemaAssert.assertValid(json)` validates against `../schema/v1/ojobpub.json` when that repo is cloned next to this one, otherwise against `src/test/resources/ojobpub.schema.json`. Keep that copy in sync when the schema changes. Format assertions (`date`, `date-time`, `uri`) are switched on explicitly, because networknt treats `format` as an annotation under 2020-12; `SchemaAssertTest` guards this.
- **HEAD needs a real server:** MockMvc keeps the body that the servlet container drops, so the HEAD test is `HeadRequestTest` on a random port. The other HTTP tests (`FeedControllerTest`) use MockMvc with `spring.jackson.property-naming-strategy=SNAKE_CASE` set, to prove the app's Jackson settings do not leak into the feed.
- **Auto-configuration conditions** are tested with `WebApplicationContextRunner` in `OJobPubAutoConfigurationTest`. That class also covers the component-scan case.

## Conventions

- New schema rules go into `Normalizer` together with a test, never into the records or into `FeedService`.
- Properties, bean names and the public API are documented in `README.md`; keep it in sync.
