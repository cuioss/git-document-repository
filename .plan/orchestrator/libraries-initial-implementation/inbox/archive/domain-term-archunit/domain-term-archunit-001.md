envelope_version=1
sender_type=plan
sender_id=domain-term-archunit
epic=libraries-initial-implementation
kind=finding
created=2026-12-04T16:29:37Z

## Report: `DomainTermAbsenceTest` migrated to ArchUnit (PR #106, merged)

Run on 2026-12-04 outside plan-marshall, as a plain Claude Code task: `.plan/temp/migrate-domain-term-test-archunit.md`
in the main checkout. There is no plan, queue row or landing for it; `sender_id` names the task.

### Landed

- cuioss/git-document-repository#106, squash-merged through the merge queue as `c051c0a` on 2026-12-04T15:04:15Z, on the
  owner's instruction "land it". The `Maven Build` run on `main` (47360714186) succeeded on Java 21, 25 and 27,
  `sonar-build` and `deploy-snapshot` included. Nothing under `.github/` changed; no release.
- The six `DomainTermAbsenceTest` state GDR-GEN-1 as an ArchUnit rule over the main output directory of their module, in
  place of the hand-written class scan. Each still asserts itself that a public type was imported; `git-core` still
  asserts that every exported package holds one.
- New dependency, approved by the owner on 2026-12-04: `com.tngtech.archunit:archunit` 1.5.1 in test scope in the six
  module POMs, version managed by `cui-java-bom` 1.7.7. No `archunit-junit5`, no shared helper, no test-jar. The
  enforcer rules are unchanged and accepted it.
- Documentation: `AGENTS.md`, `git-core/doc/design.adoc` (Reactor Build Checks, third-party dependencies), the section
  GDR-GEN-1 of every module design document, and the six module rows of the dependency table in
  `doc/requirements/general.adoc`. The statements of GDR-GEN-1 are unchanged. The sentence saying an architecture test
  had been rejected because it needed a new dependency is removed.

### Verification

- `verify -Ppre-commit` and `verify` green locally on Java 25, 3059 tests, before the last commit, which changed only
  the dependency table. CI was green on that commit (`e82d0c3`).
- The rule was shown to fail, locally and not committed: with `pathchange` added to the terms of `git-core`, the test
  failed naming the public nested type `de.cuioss.git.document.core.RepositoryReader$PathChange`.

### Review

- One review comment (CodeRabbit): the dependency table did not list ArchUnit. The task file had excluded
  `doc/requirements/`; asked, the owner decided to add it. Fixed in `e82d0c3`, thread resolved.
- CodeRabbit skipped the second commit. Sourcery was over its review budget on the first commit; its check passed on
  the second.

### Open, no decision taken

- ArchUnit 1.5.1 declares `slf4j-api` 2.0.19, JGit brings 2.0.18. In `git-store`, `git-forms`, `git-timestamp` and
  `git-directory` ArchUnit's path is the nearer one, so these four modules build and test against 2.0.19 while their
  consumers receive 2.0.18 (`dependency:tree -Dverbose`). `git-core` and `git-testing` stay on 2.0.18. Excluding
  `slf4j-api` from ArchUnit in those four POMs would be the candidate remedy; it was not tried. The owner was told and
  said only "land it".

### For staged specs

- A spec that adds a dependency has to name both places that list it: the section GDR-GEN-1 of each declaring module's
  design document, and the dependency table under GDR-GEN-1 in `doc/requirements/general.adoc`, also for test scope.
- The rule matches the fully qualified name, so it is slightly stricter than the scan: a public type nested in a
  non-public type whose name holds a term is now reported too.
- A search of the open specs (PLAN-33, PLAN-34), the resume anchor and the queue view for the test, ArchUnit and
  "architecture test" found no passage this change makes wrong; the one hit, "no domain terms" in PLAN-34, still holds.
- The squash commit on `main` carries the pull request description as its message, as the merge queue set it.
