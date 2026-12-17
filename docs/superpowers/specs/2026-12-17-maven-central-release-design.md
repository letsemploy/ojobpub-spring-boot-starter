# Maven Central release on tag: Design

Date: 2026-12-17. Status: approved 2026-12-17 (short design, small change).

## Intent

Pushing a tag `vX.Y.Z` publishes `org.letsemploy:ojobpub-spring-boot-starter:X.Y.Z` to Maven Central, so other Spring Boot apps can depend on it. Same model as `../publisher-python-sdk/.github/workflows/publish.yml` (PyPI).

## Goals / non-goals / anti-goals

- Goal: tag push → CI → signed release on Central, published automatically (owner, 2026-12-17: no manual "Publish" click in the portal).
- Non-goals: GitHub release with changelog, snapshot publishing, release notes.
- Anti-goal: an untested or unsigned artifact on Central. Central releases are permanent, so the tests must pass in the same workflow before anything is uploaded.

## Constraints

- Central Portal via Sonatype's `central-publishing-maven-plugin` (OSSRH is shut down). Central requires: sources and javadoc JARs, GPG signatures, POM `name`, `description`, `url`, `licenses`, `developers`, `scm`.
- Owner prerequisites, outside this repo: verify namespace `org.letsemploy` on central.sonatype.com (DNS TXT on letsemploy.org), create a GPG key and publish its public key to a keyserver, create a Central user token. Store them in a GitHub environment `maven-central` as `CENTRAL_TOKEN_USERNAME`, `CENTRAL_TOKEN_PASSWORD`, `GPG_PRIVATE_KEY`, `GPG_PASSPHRASE`.

## Approaches

| Approach | Trade-off |
| --- | --- |
| **`central-publishing-maven-plugin` + `release` profile (chosen)** | Sonatype's supported path; signing/sources/javadoc only in the profile, so `mvn verify` stays fast. |
| JReleaser | One more tool and config file for the same result. |
| Old OSSRH / nexus-staging | Shut down. |

## Design

- `pom.xml`: add `developers` (Rene Moser) and `scm` (github.com/letsemploy/ojobpub-spring-boot-starter). Profile `release` with `maven-source-plugin`, `maven-javadoc-plugin`, `maven-gpg-plugin` (passphrase from `MAVEN_GPG_PASSPHRASE`), `central-publishing-maven-plugin` (`publishingServerId` `central`, `autoPublish` true, `waitUntil` `published`). The version in the POM stays `0.1.0-SNAPSHOT`.
- `.github/workflows/release.yml` on `push: tags: ["v*"]`: job `test` reuses `ci.yml` (add `workflow_call` to it); job `publish` (needs test, environment `maven-central`) sets the version from the tag with `versions:set`, then `mvn -B -Prelease deploy -DskipTests`. `actions/setup-java` writes the `central` server credentials and imports the GPG key.
- README and CLAUDE.md: a Release section with the prerequisites and `git tag v0.1.0 && git push origin v0.1.0`.

## Left to the builder

Plugin versions (latest stable), how the javadoc/gpg plugins are configured to pass in CI.
