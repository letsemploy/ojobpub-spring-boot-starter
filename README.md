# oJobPub Spring Boot Starter

Serves your job openings as an [oJobPub 1.0](https://docs.letsemploy.org/ojobpub/specification/) feed at
`/.well-known/ojobpub.json`. You supply the jobs; the starter makes the document schema-valid and
handles HTTP caching and `lastUpdated`.

Requires Spring Boot 4 (Spring MVC) and Java 17+.

## Install

```xml
<dependency>
    <groupId>org.letsemploy</groupId>
    <artifactId>ojobpub-spring-boot-starter</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

## Configure

```properties
ojobpub.employer.name=Acme AG
ojobpub.employer.location.city=Zürich
ojobpub.employer.location.country=CH
ojobpub.employer.industry=Software
ojobpub.employer.url=https://www.acme.example
```

| Property | Required | Notes |
| --- | --- | --- |
| `ojobpub.employer.name` | yes | 1..255 characters; startup fails without it |
| `ojobpub.employer.location.city` | no | headquarters, also used for jobs without a location |
| `ojobpub.employer.location.country` | no | ISO 3166-1 alpha-2, e.g. `CH` |
| `ojobpub.employer.industry` | no | |
| `ojobpub.employer.url` | no | |
| `ojobpub.enabled` | no | default `true` |

## Supply the jobs

Register exactly one `JobSource` bean. The feed is served as soon as it exists.

```java
@Bean
JobSource jobSource(JobRepository repository) {
    return () -> repository.findOpen().stream()
            .map(j -> Job.builder(j.getTitle(), URI.create(j.getUrl()), JobType.PERMANENT, "de", j.getPublishedAt())
                    .location(j.getCity(), "CH")
                    .description(j.getTeaser())
                    .workType(WorkType.HYBRID)
                    .applyBefore(j.getDeadline())
                    .build())
            .toList();
}
```

`JobSource.jobs()` is called on every request to the feed; the starter has no cache. If loading
the jobs is expensive, cache inside your `JobSource`.

## What the starter does to your jobs

- Strips HTML from text (`<script>` and `<style>` with their content), decodes entities and collapses
  whitespace. `description` is shortened to 1000 characters on a word boundary, ending in `…`;
  `title`, `category` and `referenceId` to 255.
- Lower-cases `language` and upper-cases country and currency codes. An unknown country or currency
  is dropped from the job, not the whole job.
- Tags: trimmed, de-duplicated (case-insensitive), tags over 28 characters dropped, at most 16 kept.
- Salary and workload: negative amounts and workloads over 100 % are dropped, swapped min/max fixed.
- A job without a location gets the employer's headquarters.
- URLs are percent-encoded (`/jobs/zürich` → `/jobs/z%C3%BCrich`); an `ojobpub.employer.url` that is not an
  absolute http(s) URL is left out.
- Optional dates outside the years 0000–9999 (e.g. `LocalDate.MAX` as "open-ended") are left out.
- Jobs whose `applyBefore` has passed are left out.
- A job that is still invalid (missing title, `jobType`, `publishedAt`, unknown language, no
  absolute http(s) URL, a URL used twice) is left out and logged at WARN with the reason. It never
  breaks the feed.

## HTTP

`GET` and `HEAD /.well-known/ojobpub.json`:

- `Content-Type: application/json`, `Access-Control-Allow-Origin: *`, `Cache-Control: public, max-age=900`
- `ETag` (content hash) and `Last-Modified` (`lastUpdated`); `If-None-Match` and `If-Modified-Since`
  give `304`.
- `503` instead of a feed when `JobSource` throws, returns `null`, or returns jobs of which none is
  valid. An empty feed would tell consumers that all your jobs are gone. An empty list from
  `JobSource` is a valid feed with `"jobs": []`.

## Spring Security

The starter does not touch your security configuration. Permit the feed:

```java
@Bean
SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    http.authorizeHttpRequests(auth -> auth
            .requestMatchers("/.well-known/ojobpub.json").permitAll()
            .anyRequest().authenticated());
    // ...
    return http.build();
}
```

## Caveats

- `lastUpdated` is kept in memory. It changes only when the content changes, but a restart bumps it
  once and several instances behind a load balancer can report different values. The `ETag` is
  derived from the content and is the same everywhere.
- The path is relative to `server.servlet.context-path`. The feed must be reachable on your apex
  domain (`https://example.com/.well-known/ojobpub.json`); with a context path or on another host,
  redirect or proxy that URL to the app, see
  [Serve the Feed](https://docs.letsemploy.org/publishing/serve/).

Replace any bean (`Normalizer`, `FeedService`, `FeedController`, or the route `ojobpubRouterFunction`) by
declaring your own.

## Development

```sh
mvn verify
mvn test -Dtest=NormalizerTest#descriptionIsTruncatedAtWordBoundary
```

Generated documents are validated against `../schema/v1/ojobpub.json` when the
[schema repository](https://github.com/letsemploy/schema) is cloned next to this one, otherwise
against the copy in `src/test/resources/ojobpub.schema.json`.

Dependencies are updated by Renovate (`renovate.json`): minor and patch updates are grouped weekly
and auto-merged once CI passes; majors wait for review.

## Release

Pushing a tag `vX.Y.Z` runs `.github/workflows/release.yml`: CI first, then the version is set
from the tag (the POM stays at `0.1.0-SNAPSHOT`), and the signed artifacts with sources and javadoc
are published to Maven Central automatically. Central releases are permanent; tags other than
`vX.Y.Z` are refused.

```sh
git tag v0.1.0 && git push origin v0.1.0
```

One-time setup, outside this repository:

1. Verify the namespace `org.letsemploy` on https://central.sonatype.com (DNS TXT record on
   `letsemploy.org`) and create a user token there.
2. Create a GPG key and publish the public key to `keyserver.ubuntu.com` (on `keys.openpgp.org` the key
   has no user ID until you verify its email, and Central's signature check can fail).
3. In the GitHub repository settings, create the environment `maven-central` with the secrets
   `CENTRAL_TOKEN_USERNAME`, `CENTRAL_TOKEN_PASSWORD`, `GPG_PRIVATE_KEY` (ASCII-armored) and
   `GPG_PASSPHRASE`.

Build the release locally without publishing: `mvn -Prelease verify` (needs a GPG key; the
passphrase comes from `MAVEN_GPG_PASSPHRASE`).

## License

Apache-2.0
