# PLAN-34: What counts as a version, and who may approve it

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Four findings of severity high of the quality report (reviewed at `7169aa74`): a pushed tag or a later save lets a submitter approve
their own document, an unsigned change reaches `main` behind a signed version of a numbered entry, and a key nobody allocated
creates an entry. After this plan a version is a tag at the version commit on `main`, a completed finalize stays completed, and the
checks for CI follow a version to its source.

## Deliverables

1. **A tag is a version only when it points at the version commit of that document and number on `main`** (owner, 2026-12-25; SEC-B-1,
   and with it SEC-B-9 and SEC-B-10). Today the tag with the highest number counts, whatever it points at
   (`CloneReader.latestVersionTarget`, read by `VersionHistory`), so a pushed tag moves the boundary of the four-eyes rule, is
   anchored like a version and decides the next number. One rule, held once in `git-store` (`DocumentFinalization.versionShaped`
   knows the shape), serves the four-eyes rule, the finalize and its next number, the anchoring, the listing of versions and the main
   classes. `VerifyFourEyes` and `VerifyAnchors` report every other version tag and exit `1`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A completed finalize is not performed again** (FORMS-A-9). `TransitionContext` asks whether a version holds the present tip
   (:383-384), so after a save in the finalized state the finalize looks unfinished and runs once more, past `distinct-from`. A
   finalize is complete when a version holds the commit that entered the state; one that failed stays resumable. The definition in
   `git-forms/doc/design.adoc` follows.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **`VerifySignatures` follows a version to its source** (SEC-B-3). The version commit of a numbered entry has `main` as its only
   parent and names its source in the trailer `Source-Commit`, which `SignatureVerification` never follows. The commits behind that
   trailer are checked as well; a missing source is a finding.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A key of a numbered kind that names no entry is refused** (FORMS-A-1). `TransitionContext` (:604) allocates only for a ULID and saves
   every other key as it is. On every attempt such a key is refused when neither the tip nor `main` holds a file of its directory.
   The three tests that create entries this way are adapted.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Documents.** The requirements (GDR-FORMS-20, GDR-STORE for versions, verification and anchoring), the designs, the guides (protect
   version tags, checkpoint tags, anchor notes and collection branches on the server: NEW-STORE-E-1), the affected concepts, `AGENTS.md`
   and the quality report.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
6. **A restore never takes back what was published** (landings/PLAN-31.md M1, m1, m2; not a finding of the quality report). When a stage
   operation's push is published but not acknowledged, `DraftStaging.restore` recognises only the very draft commit the call wrote. An
   autosave before the save read the draft makes the record name another commit, and the next save reverts the published
   completion; an autosave just before the restoring write is lost; a failed `takeBack` leaves a restore that is published later. Decide
   from what the save applied: a record whose draft commit is the call's or descends from it. Write the restore only onto the tip that
   was read. In the documents, GDR-STORE-3 (a fetch records nothing) and `doc/concepts/storage-engine.adoc:84-85` (a per-key branch
   starts empty) say what holds.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. In `README.adoc` the row of the finding in _The Findings That Matter
  Most_ names the pull request too. A finding fixed in part says what is left. No other finding is marked.
- Only the findings named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway;
  every other one stays for a later plan (operator, 2026-12-25).
- Each fix starts with a test that asserts the right behaviour and fails before the fix. The review's own tests are not in the
  repository; the evidence of each finding says what they did.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value or a path of a document.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the
  very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- Every finding named in the deliverables has a test that failed before the fix, and its line `*Fixed:*` in the quality report.
- A test pushes a version tag onto the submit commit, for a document and for a numbered entry: the submitter's approval is
  `SAME_PERSON`, `editors` included; `VerifyFourEyes` and `VerifyAnchors` report the tag; the next finalize gets the right number.
- A test finalizes, saves within the finalized state (a stage, and a transition that stays there; a document and a numbered entry)
  and repeats the finalize: `TRANSITION_REFUSED`, no new version. A failed finalize is still resumed.
- A test puts an unsigned commit behind the version of a numbered entry: `VerifySignatures` of `main` reports it, and reports a
  source that is gone.
- A test performs a first transition with `R-002` and with `foo` in a collection without such entries: both are refused, nothing is
  written, and the counter goes on.
- A test lets an autosave land between the draft write of a stage operation and the save's read of the draft, publishes the push and
  loses its answer: the next save keeps the completion. A second one lets the autosave land before the restoring write: its change is
  still published later. A third one lets the record fail: nothing published is reverted. The first two fail at `c0b2d9b7`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `VersionHistory` takes the commits since `CloneReader.latestVersionTarget` (`VersionHistory.java:92`), at `c0b2d9b7`.
  - verdict: corroborated | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: VersionHistory.java:92.
- OBSERVED: a finalize counts as complete when a version holds the present tip (`TransitionContext.java:383-384`), at `c0b2d9b7`.
  - verdict: corroborated | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: TransitionContext.java:383-384.
- OBSERVED: only a ULID allocates a number, and any other key is saved as it is (`TransitionContext.java:604`), at `c0b2d9b7`.
  - verdict: corroborated | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: TransitionContext.java:604.
- HYPOTHESIS: `DocumentFinalization.versionShaped` (:867) is enough to recognise a version commit from its tag alone; confirm there.
  - verdict: unverifiable | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: versionShaped is at DocumentFinalization.java:867 and takes a source id; the run decides.
- OBSERVED: `DraftStaging.restore` asks `AppliedDrafts.isUnsettled` for the call's commit only (`DraftStaging.java:234`), at `c0b2d9b7`.
  - verdict: corroborated | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: DraftStaging.java restore; AppliedDrafts.isUnsettled compares one id.

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/concepts/`
- OBSERVED: `doc/quality-report/`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-24, PLAN-30, PLAN-31
- Overlaps with: PLAN-24 and PLAN-35 (`git-store`, `git-forms`); never beside them. PLAN-24 may move the version tags and the lines above:
  re-read this spec at `main` before the emit.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-34-versions-and-four-eyes.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
