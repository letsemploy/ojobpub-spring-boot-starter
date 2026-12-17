# Maven Central Release Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Pushing tag `vX.Y.Z` publishes a signed `org.letsemploy:ojobpub-spring-boot-starter:X.Y.Z` to Maven Central automatically.

**Architecture:** A `release` Maven profile adds sources, javadoc, GPG signing and Sonatype's Central publishing plugin. A tag-triggered workflow reuses CI, then deploys with that profile.

**Tech Stack:** Maven 3.9, `central-publishing-maven-plugin` 0.12.0, `maven-gpg-plugin` 3.2.8, `maven-source-plugin` 3.4.0, `maven-javadoc-plugin` 3.12.0, `versions-maven-plugin` 2.26.0, `actions/setup-java@v6.3.0` (inputs `server-id`, `server-username-env-var`, `server-password-env-var`, `gpg-private-key`, `gpg-passphrase-env-var`).

**Spec:** `docs/superpowers/specs/2026-12-17-maven-central-release-design.md`

## Global Constraints

- Server id `central`; GitHub environment `maven-central`; secrets `CENTRAL_TOKEN_USERNAME`, `CENTRAL_TOKEN_PASSWORD`, `GPG_PRIVATE_KEY`, `GPG_PASSPHRASE`.
- `autoPublish` true, `waitUntil` `published`.
- POM version stays `0.1.0-SNAPSHOT`; only CI sets the release version from the tag (`${GITHUB_REF_NAME#v}`).
- `mvn verify` without the profile must not need GPG.
- These are build configuration files; there is no unit test. Each task is verified by a command whose output is stated.

## Review Focus

1. A tag that is not a plain version (`v1.0` typo, `vfoo`): `versions:set` accepts anything, so Central would get a bad version. Check the tag matches `^v[0-9]+\.[0-9]+\.[0-9]+$` before deploying (Task 2).
2. Javadoc errors (doclint) fail the release only at tag time: the release profile must be built locally in Task 1.
3. The GPG passphrase must reach gpg non-interactively in CI: verified locally with a throwaway key and `MAVEN_GPG_PASSPHRASE`.
4. A failing test must stop the release: `publish` needs `test`.

---

### Task 1: POM metadata and `release` profile

**Files:** Modify `pom.xml`

- [ ] **Step 1:** Add `<developers>` (id `resmo`, name `Rene Moser`) and `<scm>` (`url` https://github.com/letsemploy/ojobpub-spring-boot-starter, `connection` `scm:git:https://github.com/letsemploy/ojobpub-spring-boot-starter.git`, `developerConnection` `scm:git:ssh://git@github.com/letsemploy/ojobpub-spring-boot-starter.git`).
- [ ] **Step 2:** Add profile `release`: `maven-source-plugin` (`jar-no-fork`), `maven-javadoc-plugin` (`jar`), `maven-gpg-plugin` (`sign` in `verify`), `central-publishing-maven-plugin` (`<extensions>true</extensions>`, `publishingServerId` `central`, `autoPublish` true, `waitUntil` `published`).
- [ ] **Step 3: Verify locally with a throwaway key.** In the scratchpad: `GNUPGHOME=<tmp> gpg --batch --passphrase test --quick-gen-key "ojobpub test" default default never`, then `GNUPGHOME=<tmp> MAVEN_GPG_PASSPHRASE=test mvn -B -Prelease verify`.
  Expected: BUILD SUCCESS; `target/` contains `ojobpub-spring-boot-starter-0.1.0-SNAPSHOT.jar`, `-sources.jar`, `-javadoc.jar`, each with a `.asc`. Also `mvn -q verify` (no profile) still passes without GPG.
- [ ] **Step 4:** Commit `"build: release profile for Maven Central"`.

### Task 2: Release workflow and docs

**Files:** Create `.github/workflows/release.yml`; modify `.github/workflows/ci.yml` (add `workflow_call:`), `README.md`, `CLAUDE.md`

- [ ] **Step 1:** `ci.yml`: add `workflow_call:` to `on`.
- [ ] **Step 2:** `release.yml`: `on: push: tags: ["v*"]`, `permissions: contents: read`. Job `test`: `uses: ./.github/workflows/ci.yml`. Job `publish`: `needs: test`, `environment: { name: maven-central, url: https://central.sonatype.com/artifact/org.letsemploy/ojobpub-spring-boot-starter }`, steps: checkout; setup-java (temurin 17, maven cache, server/gpg inputs from Global Constraints); a step that fails unless `GITHUB_REF_NAME` matches `^v[0-9]+\.[0-9]+\.[0-9]+$`; `mvn -B versions:set -DnewVersion="${GITHUB_REF_NAME#v}" -DgenerateBackupPoms=false`; `mvn -B -Prelease deploy -DskipTests` with env `MAVEN_USERNAME`, `MAVEN_PASSWORD`, `MAVEN_GPG_PASSPHRASE` from the secrets.
- [ ] **Step 3: Verify the workflow syntax:** `python3 -c "import yaml,sys;yaml.safe_load(open('.github/workflows/release.yml'))"` and, if available, `actionlint`. Locally: `mvn -B versions:set -DnewVersion=9.9.9 -DgenerateBackupPoms=false` changes only `<version>` (check `git diff pom.xml`), then `git checkout pom.xml`.
- [ ] **Step 4:** README and CLAUDE.md: a "Release" section: owner prerequisites from the spec, then `git tag v0.1.0 && git push origin v0.1.0`; releases are permanent; tags must be `vX.Y.Z`.
- [ ] **Step 5:** Commit `"ci: publish to Maven Central on version tags"`.
