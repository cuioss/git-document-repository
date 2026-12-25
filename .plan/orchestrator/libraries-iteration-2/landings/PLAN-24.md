# Landing analysis: PLAN-24, logical aliases, links in a path form, the rollover of an alias

epic: libraries-iteration-2
workstream: WS-06
pr: #236, #242

- Pull requests: #236, merged through the merge queue as `a865e7b9` (head `cec80fe5`, 100 files), and #242, merged as
  `3bba92e3` (head `a4fe5c20`, 41 files), both on 2026-12-25. Together 137 files, +4540 / −1264
  (`git diff 28d2f8f2 3bba92e3`). The split is the lane's own: the change passed the reviewers' limit of 100 files.
- Run: `/land-spec`, runbook lane `rb-24-logical-aliases-and-path-links`, Fable 5.2, effort not named, plugin 0.1.2319.
  Landing message `rb-24-logical-aliases-and-path-links-001` (landing-check: complete except `total_tokens`, which the
  lane sends as `unknown`).
- Re-read at 2026-12-25 20:57 UTC, after both merges: `merge_allowed: true` and 0 unresolved threads on both; the checks
  of #242 pass (`build (25)`, `build (27)`, `sonar-build`, `conclusion`). The gate counts 0 review-body findings on both
  against the run's 13 (11 and 2): the known parser gap, `undecidable` by the rule of the landing-payload spec, not a
  false claim; the lane says so itself.
- Sonar: the quality gate is `OK` on both pull requests with the reliability and security ratings of new code at 1. The
  open-issue read is `undecidable` after the merge (`head_revision_unavailable`), so `sonar_open_new_issues=0` is **not
  re-verified**. The issue search lists 9 issues on #236 and 2 on #242 without a status, among them the three rules the
  lane says it fixed (`java:S3077`, `java:S6218`, `java:S8491`) and `java:S5998` on `StoreRepository.java` (the segment
  pattern at :55, :99), `java:S1075` on `RunningNumbers.java` and `java:S1130` on `AliasDocumentsTest.java`, whose state
  was not read.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`S/` = `git-store/src/main/java/de/cuioss/git/document/store/`, `F/` = `git-forms/src/main/java/de/cuioss/git/document/forms/`,
`ST/` and `FT/` = the same packages under `src/test`; at `3bba92e3`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | Concept, decisions and requirements | shipped-as-specified | ADR 0018; GDR-STORE-28, -30, -31; GDR-FORMS-8, -10, -23, -24; the two concepts. The four questions were answered by the owner on 2026-12-25 (the asking itself cannot be read) |
| 2 | Logical aliases in the registry | shipped, with m2 and m4 open | `S/RepositoryRegistry.java:129-168`; `ST/LogicalAliasTest.java:109-136` compares the whole detail and asserts the values absent |
| 3 | The path form of a link | shipped-as-specified | `S/TypedLink.java:78-109`; `ST/TypedLinkTest.java:61-166`, `FT/TypedLinkCheckTest.java:332, 355, 388`; tag references, `{parts}` in the link template, the inbox link text, the reserved `catalogs` and `PER_KEY` ids are each decided |
| 4 | The rollover of an alias by date | shipped, with M1 and M2 open | `S/AliasDocuments.java:156-196`, `S/RepositoryRegistry.java:210-220`, `F/RunningNumbers.java:124-162`, `F/TransitionStep.java:329-337`; `ST/AliasDocumentsTest.java:289-344`, `FT/AliasRolloverTest.java:245-294` |
| 5 | Documentation | shipped-as-specified | design, usage, extending of `git-forms`, the READMEs and `AGENTS.md`; the documents of `git-directory`, `git-messaging`, `git-messaging-inbox` in #242 (not read by the analysis) |

Added beyond the spec, by a review finding of #236: the option `--path <path>` of `ListDocuments`, `VerifyFourEyes` and
`VerifyOutput` (`F/PathOption.java`), with M3 open. No file of the 137 is unexplained by a deliverable (test files judged
mostly by name).

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only: no build, no test run, no
write. It reports that it kept the read-only instruction. Verdict: **layer 1 sound; layer 2 implemented, one test that
cannot fail; layer 3 no blocker, three majors (M1, M2, M3), four minors.** The orchestrator re-read M1, M2, M3 and the
vacuous test at their lines; they hold as stated. The other points are the leaf's and were not re-read.

### Layer 1 — Specified

- P0 to P3 (the colon form, `find(alias)`, a kind names an alias, an entry without a path) held at `28d2f8f2`:
  checked, confirms. Persisted as `corroborated` at `3bba92e3`.
- P4 (the index answers across repositories) does not hold (`S/StoreIndex.java:388-393`, one clone); known before the
  run, `AliasDocuments` was built for it. The settled `contradicted` stands.
- The three Done-when conditions are consistent with each other and with the code. "Naming the field path" is a property
  of the check in `git-forms`; "one link resolves to both" needs ids unique across the repositories of an alias (M1).

### Layer 2 — Implemented

- Every deliverable and Done-when condition traces to code and to a test that can fail (table above).
- **A test that cannot fail:** `FT/VerifyFourEyesTest.java:327-328`. The only case of `--path isms` expects `DISTINCT` on
  a repository without versions, so it passes whether or not the path is honoured. Re-read. It belongs to M3.
- The lane's claims hold against the diff. Its residue is confirmed where read (the colon-form reference in
  `doc/quality-report/git-directory-catalogs.adoc`); the counter path that is a directory was not verified.

### Layer 3 — Correct

- **M1 (major): two entries of one alias can receive one number.** `F/TransitionStep.java:329-337` reads the counter of
  the earlier repository only while the later one has no counter file, and nothing stops the earlier repository from
  allocating afterwards. Trigger: an entry first saved through the transitions of the earlier repository after the later
  one allocated its first number (an instance with the old wiring, or a draft made before the day), or an earlier clone
  that was not fetched: `F/RunningNumbers.java:154-159` compares local references with fetched ones only. Effect: one
  number in both repositories, `AliasDocuments.locate` answers the earlier entry and no link reaches the later one.
  `git-forms/doc/design.adoc:3512` states "the earlier repository takes no new entry" as the application's duty;
  GDR-FORMS-24 (`doc/requirements/git-forms.adoc:486-487`) and the Javadoc (`F/RunningNumbers.java:125-128`) state the
  guarantee without that condition. Re-read.
- **M2 (major): a listing for the retention can answer `OK` with no document.** `S/AliasDocuments.java:93-110` checks
  that the indexes are those of the alias's entries and never compares the collections of an index with the path of its
  entry; `S/StoreIndex.java:439-455` accepts any declared collections. `KindConfiguration` gives every kind the path of
  the first entry. Trigger: a later entry with another path whose index contributors come from definitions not re-placed
  with `Kind.at`. Effect: `documents()` is `OK` and empty for that repository and `locate` refuses its links; an operator
  could delete a repository that holds documents (GDR-STORE-31). It needs a wiring error. Re-read (`of`, `open`).
- **M3 (major): `VerifyFourEyes` exits `DISTINCT` for versions it did not check.** `F/VerifyFourEyes.java:252-321`: the
  version tags are found by collection, not by path, but with a missing or wrong `--path` no commit changed the directory
  the layout names, so `TransitionGuards.names` is false for every performer and the run prints nothing and exits 0.
  After a rollover to a further path in one repository each run passes the other path's versions the same way.
  `git-forms/doc/design.adoc:3480` says such a run "finds no document and reports none". Re-read.
- Confirmed by reading: `current(alias, now)` at the boundary day (UTC); the round trip of `TypedLink` and its refusals
  of empty, leading, trailing and double slashes and of the colon form; the refusal of the first save while the earlier
  counter is unreadable, negative or behind; no link value, tag or name in a detail, log line or exception.
- Not shown by reading: whether `file://localhost/p` and `/p` are one key for the overlap check
  (`S/RemoteKey.java:112-138`); a rollover to a further path inside one repository end to end (only the registry is
  tested, `ST/LogicalAliasTest.java:223-232`).

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|---|---|---|
| No catch or throw of a raw broad type | conforms | search of the changed lines |
| Expected outcomes are results | conforms | registry, link, listing and counter refusals |
| No domain term in a public type | conforms | `AliasDocuments`, `TypedLink.Part`, `RunningNumbers.Earlier` |
| JSpecify and Javadoc on public API | conforms | the members read (not every file in full) |
| One `LogRecord` holder per module | conforms | no holder changed |
| GDR-NFR-3 | conforms | changed sources read; `PathOption` does not echo the value |
| No new dependency, `.github/project.yml` untouched | conforms | diff of `pom.xml`, `.github`, `module-info.java` is empty |
| No test reads a document | conforms | pattern search over the changed tests (limited pattern) |
| Reads through `RepositoryReader` | conforms | `CloneReader.isDirectory` |
| Next free requirement numbers | conforms | GDR-STORE-30, -31; GDR-FORMS-23, -24 |
| Current state only in documents | conforms | `git-store`, `git-forms`, requirements, concepts, `AGENTS.md`; the other modules' documents not read |

## Minors kept here (no deliverable)

- m1 `S/CloneOpening.java:184-186`: only the declared collections are checked against the path; no written key and no
  `Definition` is compared with `writer.path()` (GDR-STORE-30).
- m2 `S/CloneOpening.java:180-186`: a collection name unique in a repository across its aliases is checked by
  `KindConfiguration` only; two writers with an equal hand-declared name are accepted.
- m3 `S/AliasDocuments.java:167-196`: the listing names what the index holds, so a collection without a contributor is
  left out with `OK` (the Javadoc says so, the requirement does not).
- m4 `F/TransitionStep.java:330-331`: without `Definition.continuing` the later repository starts at 1 again, with no
  refusal (documented).
- info `F/VerifyOutput.java:194-196`: a wrong or missing `--path` exits `MATCHING` over zero units; `ListDocuments`
  prints nothing (documented).
- The lane's residue: `Kind` has nine components; catalogs, persons and the inbox lie at the root of their repository
  only; `TransitionStep` reads a counter path that is a directory as an empty counter; the colon-form reference in
  `doc/quality-report/git-directory-catalogs.adoc`; deleting an earlier repository needs a counter floor in the later
  one (documented, not built).

## Metrics and Anomalies

- `total_tokens`: unknown (the lane measures none). Steps: setup, implement, build-gate, self-review (clear), pr,
  reviews, merge: all done.
- Reviews: CodeRabbit, two reviews on #236 (10 threads, 11 body findings) and one on #242 (4 threads, 2 body findings),
  all answered by the lane's count. Sourcery refused #236 for its size.
- Four commits no reviewer saw (CodeRabbit's hourly limit): `15aab1e1`, `cec80fe5` in #236, `b7cbabed`, `a4fe5c20` in
  #242. The analysis read the affected code in its final state only.
- #236 was enqueued without a second run of the gates after `origin/main` moved in `CLAUDE.md` and the land-spec skill
  (no source). The body of #242 was updated after its merge, because the update before the enqueue failed.
- Executor and lane versions differed by the last number (0.1.2312 against 0.1.2317, 0.1.2319 against 0.1.2322).

## Routing and Merge Behavior

- Two pull requests through the merge queue, no auto-merge, no collision with PLAN-36 (running beside it; only
  `AGENTS.md` shared).
- `cleanup_owed=false`; the worktree `24-logical-aliases-and-path-links` is gone.

## Reconciliation Actions

- Row PLAN-24: `shipped`, `pr` = `#236, #242`, `landing` = `landings/PLAN-24.md`, plan id
  `rb-24-logical-aliases-and-path-links`; message archived; row, spec and charter archived.
- Claims 0 to 3 of the spec persisted as `corroborated` at `3bba92e3` by `libraries-iteration-2/analyze`.
- Open Defect added for M1, M2 and M3; the landing-record defect extended (#236, #242: `total_tokens`, the review-body
  count 0 against 13, Sonar not re-verified).
- PLAN-34 and PLAN-35 re-read against `3bba92e3` (cleanup of the same pass).

## Follow-Ups

- M1, M2, M3 and the test that cannot fail: the operator decides the fix plan (profile `consolidating`: a major becomes
  a deliverable; PLAN-34 and PLAN-35 are at the cap of six).
- The minors stay here.
