# PLAN-48: The anchoring reports what it finds, and what it could not do

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Ten medium findings of the quality report on the anchoring: STORE-E-1, 2, 3, 4, 5, 6, 8, 9 and 18 (`doc/quality-report/git-store-anchoring.adoc`)
and TS-1 (`doc/quality-report/git-timestamp.adoc`). Each finding holds its evidence and its recommendation; read it there first. They share
one cause: the verification and the due check know something is wrong or missing and say nothing. After this plan a verification reports a
stored proof that belongs to nothing any more, a second proof of one commit and the time each proof states; a run that had nothing to
verify says so; and a due check that made no checkpoint tells the caller.

## Deliverables

1. **A stored proof whose commit is no subject any more is a finding** (STORE-E-1, STORE-E-2). `AnchorVerification` asks whether every
   subject has a proof and never the other way round, so a deleted newest checkpoint, a deleted version made after it, a moved version tag
   and a repository set back verify clean while their proofs lie in the notes. It gets a finding kind for a proof whose commit is neither a
   version nor a checkpoint, and that finding makes the report not clean. The proof of a replaced newest checkpoint stays behind, so the
   same finding reports that case. Name the legitimate cases that must stay clean: a version above a held `main`, and each kind of
   repository the design describes.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The verification keeps the time a proof states** (TS-1, STORE-E-3). `verify` of a provider returns the time, and `AnchorVerification`
   drops it (`AnchorVerification.java:445-449`). `Report` carries the proven time of each subject. A commit that an earlier notes commit
   already proved and a later one proves again is a finding with both times. A fetch that removes or rewinds the notes reference of the
   provider or a checkpoint tag is logged as WARN.
   **Question to the owner, before the code:** whether a time before the commit time, or long after it, is a finding of its own, or stands in
   the report only (recommended: the report only, since a long outage of an authority is legitimate and no limit fits every
   installation).
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
3. **A run that verified nothing says so** (STORE-E-4), and two guards get their tests (STORE-E-18). `VerifyAnchors` prints the counts of
   checkpoints, subjects and proofs, so a CI job can tell "all verified" from "nothing found".
   **Question to the owner, before the code:** a run without any subject exits `2` with a message of its own (recommended: a clone made
   without tags is then no green check; a job for a new repository starts with its first version), or `0` with that message.
   The three tests of STORE-E-18: the verification of a shallow repository, a deleted tag a checkpoint lists, a listed notes reference.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A checkpoint that is not made is told** (STORE-E-5, STORE-E-8, STORE-E-9).
   - The list of references is measured before it is written: above the size its own reader takes (`ExplicitSave.BLOB_LIMIT`) no checkpoint
     is made, a WARN says so, and the versions are still anchored.
   - A newest checkpoint dated after the clock by more than the allowed skew is a WARN, or makes a checkpoint due; the design says which
     clock decides and why the choice is safe.
   - A checkpoint that could not be kept or tagged (`AnchorEngine.java:424`, `Checkpoints.java:298`, `:351`) ends the due check as
     `INCOMPLETE` with a detail, once the pending versions were anchored, and is logged. `CheckpointsTest.unkeptCheckpointNotPushed` pins
     the empty `OK` today and changes.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
5. **The caller learns why the provider refused** (STORE-E-6). The engine logs the outcome of a refused proof and drops the detail, so an
   operator cannot tell a clock behind the newest proof from a proof that does not read, and neither ends by itself. The reason reaches the
   caller of `anchor()` and the log. The detail of a foreign provider is not to be trusted with a secret: decide what may be passed on
   (`WritePathSecretsTest` has a provider for it) and say it in the contract of `AnchorProvider`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** GDR-STORE-15 to GDR-STORE-17 with their design; the usage guide of `git-store`: the new findings, which removals the
   verification can see and which need a copy outside, that CI needs a mirror clone, that CI runs `VerifySignatures` on the newest
   checkpoint tag and on the notes reference of the provider, the new endings of a due check with their repair (for a newest proof that
   cannot be continued: set the notes reference back to the commit before it), the limit of the list. The two statements STORE-E-2 names
   say that a replaced newest checkpoint shows as `NO_PROOF` until the next due check. The usage guide of `git-timestamp` says where the
   proven time is read. `LogMessages.adoc`, Javadoc, `AGENTS.md`, a `*Fixed:*` line for each of the ten findings.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- What PLAN-46 (#276) gives stays: the limit of the notes, the refusal before a proof is asked for, the ordered collections for the ids of a
  fetched notes tree, and a verification that holds only two proofs at a time.
- What a version is, is read from `VersionTags` only.
- Left out on purpose, no work here: SEC-B-7 (a failed listing of references; it needs one checked listing in `git-core`), the work of
  `VerifyAnchors` that grows with the square of the number of proofs, and anchoring the subjects of an earlier repository of an alias.
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix.
- No source or test below `git-core/`, `git-forms/`, `git-directory/`, `git-messaging/` or `git-messaging-inbox/` is changed: PLAN-49 and
  PLAN-50 work there. A need for it is a question to the owner.
- Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
- Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08).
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
- Tests delete the newest checkpoint tag, delete a version made after it, move a version tag and set the repository back: each run has the new
  finding and `VerifyAnchors` exits `1`. A test replaces the newest checkpoint and runs a due check: the report is not clean. Each fails at
  `12ca8979`.
- A test reads the proven time of each subject from the report, one through a token of `rfc3161`; a test proves a commit twice and finds both
  times.
- A test runs `VerifyAnchors` on a repository without a subject and reads the owner's answer; the counts are on standard output.
- A test with a list above the limit shows no checkpoint, a WARN, an anchored version and a next due check that works; a test with a newest
  checkpoint dated a year ahead shows the WARN or the checkpoint; a test with a commit that cannot be kept ends as `INCOMPLETE`.
- The three tests of STORE-E-18 exist, and the change STORE-E-18 names fails one of them.
- A test reads the reason of a refused proof from the result; a planted secret of a foreign provider is in no log line and no detail.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `AnchorVerification.verify` returns the outcome of the provider only, and `Report` holds three counts and the findings (`AnchorVerification.java:198`, `:445-449`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: AnchorVerification.java:198, :445-449
- OBSERVED: a checkpoint that `create` did not make is read as `Standing.CURRENT` (`AnchorEngine.java:424`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: AnchorEngine.java:424
- OBSERVED: `Checkpoints.due` compares the clock with the commit time of the newest checkpoint and logs nothing (`Checkpoints.java:245-258`), and `create` measures no list (`:275-302`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: Checkpoints.java:245-302
- OBSERVED: `VerifyAnchors.run` prints findings only and exits `0` for a clean report without subjects (`VerifyAnchors.java:149-153`), at `12ca8979`.
  - verdict: corroborated | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: VerifyAnchors.java:149-153
- HYPOTHESIS: no legitimate state of a repository holds a proof of a commit that is neither a version nor a checkpoint; confirm against the retention, the rollover and the held `main` before the finding counts as not clean.
  - verdict: unverifiable | checked_at: 12ca8979 | by: libraries-iteration-2/next | rescoped: n/a | evidence: the run confirms it before the finding counts

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/`
- OBSERVED: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/`
- OBSERVED: `git-timestamp/doc/`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/concepts/evidence-and-companion-stores.adoc`
- OBSERVED: `doc/quality-report/git-store-anchoring.adoc`
- OBSERVED: `doc/quality-report/git-timestamp.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-46
- After PLAN-46 (the same classes), which landed with #276 `12ca8979`. Beside PLAN-49 and PLAN-50 it shares `AGENTS.md` alone: whoever lands
  second takes `main` in.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-48-anchoring-reports-what-it-finds.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
