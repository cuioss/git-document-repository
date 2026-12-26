# Landing analysis: PLAN-34, what counts as a version, and who may approve it

epic: libraries-iteration-2
workstream: WS-08
pr: #249

- Pull request: #249, merged through the merge queue as `aa9d3b97` on 2026-12-26 02:10 UTC (head `7ef76c71`, 53 files,
  +3122 / −377, one PR).
- Run: `/land-spec`, runbook lane `rb-34-versions-and-four-eyes`, Fable 5.2, effort not named, plugin 0.1.2319.
  Landing message `rb-34-versions-and-four-eyes-001` (landing-check: complete except `total_tokens`, which the lane
  sends as `unknown`).
- Re-read at 2026-12-26 09:48 UTC, after the merge: `merge_allowed: true`, 0 unresolved threads; on the merge commit
  `build (25)`, `build (27)`, `sonar-build`, `conclusion` and Scorecard pass. Sonar: the analysed revision is the head
  `7ef76c71`; the count of open findings is `undecidable` after the merge (`head_revision_unavailable`), so the lane's
  `0` is not re-verified. The gate counts 0 review-body findings against the run's 2: the known parser gap,
  `undecidable` by the rule of the landing-payload spec; the lane says so itself.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`S/` = `git-store/src/main/java/de/cuioss/git/document/store/`, `F/` =
`git-forms/src/main/java/de/cuioss/git/document/forms/`; at `aa9d3b97`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | One rule of what a version is (SEC-B-1, -9, -10) | shipped, with M1, m1 and m2 | `S/VersionTags.java:165`; `ForeignVersionTagTest#pushedTagOnTheSubmitCommit`, `VersionTagsTest`, `AnchorNotesTest#foreignVersionTagIsNotAnchored`; `Binaries.open` through `S/CloneWrites.java:289`, `VerifyAnchors` through `S/AnchorVerification.java:309` |
| 2 | A completed finalize is not performed again (FORMS-A-9) | shipped-as-specified | `F/TransitionContext.java:500-516`; `VersionRulesTest#completedFinalizeIsNotRepeated`. The Done-when names a stage on a numbered entry, which `Definition.of` refuses (`F/DocumentTransitions.java:754-755`); tested for a document |
| 3 | `VerifySignatures` follows `Source-Commit` (SEC-B-3) | shipped-as-specified | `S/SignatureVerification.java:268`, `:463`; `VerifySignaturesTest#sourceOfAVersionIsChecked` |
| 4 | A key that names no entry is refused (FORMS-A-1) | shipped-as-specified | `F/TransitionGuards.java:242`; `VersionRulesTest#keyWithoutAnEntryIsRefused` |
| 5 | Documents | shipped | seven `*Fixed:* #249` lines (`security-integrity.adoc:102`, `:147`, `:414`, `:437`; `git-forms-workflow.adoc:60`, `:101`; `git-store-anchoring.adoc:498`); four rows of `doc/quality-report/README.adoc` name #249; no other finding marked |
| 6 | A restore never takes back what was published (landings/PLAN-31.md M1, m1, m2) | shipped-as-specified | `S/DraftReferences.java:233-288`, `StoreWriter.restoreDraft`; `StageOperationsTest` (three tests), `AppliedDraftTest` |
| 7 | `VerifyFourEyes` reports every version it did not check (landings/PLAN-24.md M3) | shipped, with M2 | `F/VerifyFourEyes.java:270-283`; `VersionRulesTest#versionsOfAnotherPathAreReported` |

No file of the diff is left unexplained. The four files of the quality report the surface named and the diff does not
touch (`documentation.adoc`, `git-store-signatures.adoc`, `security-input.adoc`, `security.adoc`) define none of the
seven findings.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only; it reports no write.
Verdict: **layer 1 sound with two premises refuted, as the lane says; layer 2 implemented, one reader outside the
rule; layer 3 no blocker; the leaf rates every point minor, the orchestrator rates two major (M1, M2), decided by the
operator.** The orchestrator re-read M1, M2, m1, m2, m4 and the two lane claims on `Binaries.open` and `VerifyAnchors`
at their lines.

### Layer 1 — Specified

- Claims 0, 1, 2 and 4 held at the parent `09794847`: checked, confirms. Already `corroborated`.
- Claim 3 (HYPOTHESIS: `versionShaped` is enough to recognise a version commit from its tag): refuted. At the parent it
  served only the search for a merged version (`DocumentFinalization.java:808`, `:867-879`), and the readers of the
  tags took the highest tag of the name form (`:973-983`). Persisted `contradicted`.
- The Done-when on a stage of a numbered entry cannot be met: a numbered kind has no stages.

### Layer 2 — Implemented

- Every deliverable and readable Done-when traces to code and to a test that can fail.
- m1: `StoreIndex.snapshot` (`S/StoreIndex.java:659-666`) resolves `<collection>/<id>/v<n>` by the tag name, without
  `VersionTags`.
- m3: no test asserts that `Binaries.open` refuses a tag of a version name that is no version (`S/CloneWrites.java:289`).
- The lane's report overstates: `VerifyFourEyes` reports foreign tags only for kinds with `distinct-from`
  (`F/VerifyFourEyes.java:281`); neither class reports `v0`, `v01` or a number of ten digits; the list of new public API
  omits `StoreReferences.versionNumberOf`, `Reason.SOURCE_MISSING`, `Kind.NOT_A_VERSION` and that
  `AppliedDrafts.takeBack` is no longer public.
- Run-only conditions (CI matrix, red runs at the named commits, `verify -Ppre-commit`) are not shown by reading; CI is
  green on the merge commit.

### Layer 3 — Correct

- No blocker.
- Sound by reading: names allow no space or pattern character; `v0`, `v01` and numbers beyond 999999999 are no
  versions; a tag on a missing, mistyped or unparseable object is foreign and ends no read; the local tag is created
  expecting none and a taken name ends `INCOMPLETE`; a failed finalize stays resumable and `gdr-reopen` is not blocked;
  `Source-Commit` only adds commits and the seen set ends cycles; the restore runs under the locks of the draft and
  re-checks tip and records before the compare-and-swap.
- The residue on a streamed commit of 5 to 16 MiB as the tip of `VerifySignatures` is older than the change
  (`SignatureVerification.start` is untouched).

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|---|---|---|
| No raw broad catch or throw, main and tests | conforms | specific types only |
| Results for expected outcomes | conforms | conflict, not found and foreign tags are results |
| Reads through `RepositoryReader` | deviates | m4 |
| No own conversion in `git-store` | conforms | no new catch of `LargeObjectException` or `ArrayIndexOutOfBoundsException` |
| Reference updates through the reader or `ReferenceUpdater` | conforms | `AppliedDrafts.java:171`, `DraftReferences.java:279`, `:327`, `DocumentFinalization.java:1031` |
| Javadoc on public API | conforms | `VersionTags`, `restoreDraft`, `unsettled`, `versionNumberOf` |
| One `LogRecord` holder, `LogMessages.adoc` in step | conforms | `GIT_STORE-105` text updated |
| GDR-NFR-3 | conforms | details name a reference or a field key |
| No test reads a document | conforms | none opens an `.adoc` |
| Documents state the current state only | conforms | diff |
| Quality-report marking | conforms | layer 2 |
| No dependency, `.github/project.yml` untouched, layering | conforms | no pom change |

## Majors (operator, 2026-12-26: both into PLAN-37)

- **M1 `S/VersionTags.java:45`, `S/DocumentFinalization.java:581-586`, `S/SaveMessage.java:76-78`: before `main`
  exists, a save commit can count as a version of another document.** The first version commit of a per-document
  collection in a repository without `main` has the working branch as its only parent, so that branch lies on the
  first-parent chain of `main`. A save onto a working branch refuses only the finalize subject of its own document.
  Input: an empty remote, a save on the branch of document A with the message `Finalize <collection>/<B> v1`, A
  finalized first, a tag `<collection>/<B>/v1` pushed onto that save. Effect: it counts as version 1 of B, is anchored,
  `VerifyAnchors` reports nothing, and the next finalize of B is `v2`. The sentence "Only a finalize writes such a
  commit" (`VersionTags.java:45`, `git-store/doc/design.adoc:948-949`) is false for that case. The leaf rates it minor.
  Re-read. Deliverable 4 of PLAN-37.
- **M2 `F/VerifyFourEyes.java:270-283`: after a rollover to a further path in one repository the check never passes.**
  A run takes one `--path`, reports the versions of the other path as not checked and exits `1`, with the same line as
  for a wrong `--path`; no invocation exits `0` unless `--since` leaves one side out. GDR-FORMS-20 demands the exit `1`
  and the design describes the lines, but no document says that the check cannot pass. The leaf rates it minor.
  Re-read. Deliverable 5 of PLAN-37.

## Minors kept here (no deliverable)

- m1 `S/StoreIndex.java:659-666`: `snapshot("<collection>/<id>/v1")` answers a tag pushed onto a submit commit as that
  version, while `Binaries.open` answers not found. The design says that any Git tag is accepted there, and GDR-STORE-6
  names listings and checks. Re-read.
- m2 `S/VersionTags.java:269-272`: every read of the versions needs the local `refs/heads/main`. In a CI checkout with
  the tags and only `refs/remotes/origin/main`, `VerifyAnchors` and `VerifyFourEyes` report every version tag as
  `NOT_A_VERSION` and exit `1`. Fail closed, but neither guide says that a local `main` is needed. Re-read.
- m3: the missing test of `Binaries.open` above.
- m4 `S/SignatureVerification.java:483-485`: `reader.open`, `getType` and `getSize` are called outside
  `RepositoryReader`; the read of the content at `:490` is wrapped. Re-read.
- info: untested branches (`SOURCE_MISSING` for a value that is no full id or names no commit,
  `SignatureVerification.java:469`, `:505-511`; the repetition of the unknown-key check per attempt,
  `TransitionGuards.java:274`). On a held clone the anchoring anchors versions of the fetched `main` that the
  verification of the local `main` reports as `NOT_A_VERSION` (documented, `git-store/doc/design.adoc:945-946`). The
  unknown-key check runs before the access check and can fetch (`F/TransitionRunner.java:136`, `:173-183`): a caller
  without the right learns whether a number exists; GDR-FORMS-5 is not broken. `Attachments.attach` has no unknown-key
  check (`F/Attachments.java:170`): a draft is written under a key no transition can publish.
- The lane's residue: `DraftReferences.discard` deletes the draft before its records; every read of the versions walks
  `main` and nothing is cached; a retargeted latest tag of a numbered entry ends the next finalize as
  `paths changed on main since the previous version`; a streamed commit of 5 to 16 MiB as the verified tip ends
  `VerifySignatures` as `FAILED` (older than the change).

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: setup, implement, build-gate, self-review (clear), pr, reviews, merge: all done.
- Self-review: 4 major, 10 minor, fixed before the pull request. CodeRabbit: two reviews, 8 inline and 2 body
  findings, all fixed with a failing test each (the Javadoc fix excepted); `7ef76c71` was seen by no full review.
  Sourcery refused the size.
- The owner decided in the run: the next number is the lowest above the highest version whose tag name is free.
- Executor 0.1.2319, lane 0.1.2326 to 0.1.2329.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-38 and PLAN-39; `AGENTS.md` was shared with PLAN-38.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-34: `shipped`, `pr` = `#249`, `landing` = `landings/PLAN-34.md`, plan id `rb-34-versions-and-four-eyes`;
  message archived; row and spec archived.
- Claim 3 of the spec persisted `contradicted`.
- Open Defects closed: the four-eyes findings of the report, the restore (landings/PLAN-31.md M1), and M3 of
  landings/PLAN-24.md. The landing-record defect extended (#249: 2).
- M1 and M2 appended to PLAN-37 as deliverables 4 and 5 (operator, question tool, 2026-12-26).

## Follow-Ups

- PLAN-37 carries M1 and M2. TS-1 (`AnchorVerification`) can be planned now that this plan has landed.
