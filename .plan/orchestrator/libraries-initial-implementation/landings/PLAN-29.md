# Landing Analysis: PLAN-29 — git-forms, the two majors, the minors and the test gaps of PLAN-14's landing

epic: libraries-initial-implementation
workstream: WS-03
pr: #92 (https://github.com/cuioss/git-document-repository/pull/92), merged through the merge queue as `100cbdecf01be1403be72fe06a550829782c8cb7` on 2026-12-01 (PR #91, the first PR of the branch, was closed and replaced by #92 to re-request the CodeRabbit review after a rate-limit wait)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-01 from the landing message `plan-29-forms-hardening-2-017` (the plan's inbox message), corroborated against git, the PR
> through the CI abstraction and the merged code. The message is a lead, not a fact; what follows states what was checked. The landing message was INCOMPLETE (`landing-check`: `complete: false`,
> missing keys `effort`, `review_body_findings_total`, `review_body_findings_handled`; recorded as an Open Defect). The plan's 16 candidate lessons were drained in the same pass (see Follow-Ups).

## Deliverable Fidelity vs Spec

The spec staged four deliverables; the landing reports four (`deliverables_total=4`, `deliverables_done=4`; functional review `deliverables_met=4`, `criteria_unevidenced=0`). All four trace to code and to tests
that can fail; two of the spec's Done-when criteria are not evidenced (L2-1). The diff is 27 files, +2156 -138, all in `git-forms`, `AGENTS.md` and `doc/`; no sibling module and no `.github/` file changed.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1(a) L3-1, a failed release is never released after a narrative-only revision | shipped-modified (the spec's recommendation widened to commit ancestry) | `TransitionContext.unreleasedTip` 214 returns `FormsResult<Optional<String>>`; for a per-document key `anyReleaseContains` 279 asks `CloneReader.contains` (`RevWalk.isMergedInto`) for each release tag; the any-tag byte comparison is gone (**re-read**). `DocumentTransitionsReleaseRetryTest.cycleIsReleasedByTheRetry` 222, `completeReleaseIsRefused` and `perDocumentReleaseTopology` pin both sides (the leaf's report). A numbered entry compares the entry file of the highest release version (`latestReleaseHolds` 289, **re-read**), whose limit is documented (L3-3) |
| 1(b) L3-2, the allocated key of a release-first numbered entry | shipped-as-specified | `TransitionSave.release` 194-203 passes `allocated` to `TransitionOutcomes.passOn(released, allocated)` and `savedNotReleased(allocated)` (**re-read**); `Result.NotPerformed` gains `allocatedKey` (`DocumentTransitions` 481, the leaf's report); `failedReleaseOfNewEntryReportsItsNumber` 515 asserts the key, version 1 under it, the counter at `1` and no second number (the leaf's report) |
| 2(a) L3-4 Period at an extreme instant | shipped-modified (a due-after result, not always an instant) | `Deadlines` bisection now treats `DateTimeException` / `ArithmeticException` as "after" (`occursAfter`, the leaf's report); `DeadlineBoundariesTest` at `Instant.MAX` and year 6,000,000; a review interval whose first occurrence lies beyond `Instant` still returns empty, documented in the specification, so "never silence" is partly overstated |
| 2(b) L3-5 one undecodable document | shipped-as-decided (the whole listing ends, documented) | `Deadlines.due` 167-182 returns the first non-ok; the Javadoc 162-165 says "by the owner's decision" (**re-read**); `DeadlinesTest` 387 pins that the key, never a value, is named |
| 2(c) L3-7 the `from` guard on resume | shipped-as-specified | `TransitionContext.enteredFrom` 253-276 reads the history of the file from the tip: the first commit whose state is not `to` must hold `from`, an absent file counts as the initial state (**re-read**); `stateReachedBySaveIsNotResumed` 332 |
| 2(d) L3-8 alias identity by remote | shipped-modified (a normalised key, documented limits) | `KindConfiguration.normalisedRemote` 328 parses with `URIish` like the registry, lower-cases scheme and path, drops the default port, `.git` and the trailing `/`, and does not strip whitespace (**re-read**); four review findings over two rounds shaped it (L3-4 below) |
| 2(e) L3-9 fetch before verification on resume | shipped-as-specified | `TransitionRunner.resume` 174-196: `verify` runs before `writer.fetch()` and sets `verified` so `run` does not verify twice (**re-read**); `IdentityVerificationTest.refusedResumableReleaseFetchesNothing` 254 counts fetches and verifier calls (the leaf's report) |
| 3(a) L3-3 the lazy pointer of `DataNode` | settled by a measurement | `DataNodeTest` 341: 100 x 1000 values with 4000-character keys, allocation bound 200 MB against at least 400 MB for eager pointers (60.8 MB per the message), skipped without per-thread allocation support; `git-forms/pom.xml` adds `--add-modules jdk.management` and `--add-reads` for the test compilation only, a JDK module and no dependency (**re-read**, the diff) |
| 3(b) L3-10 `validate` at depth 128 under a chain of 127 | settled as a defect, reported and not fixed | `NestingDepthTest.validateDepthTimesChainOverflows` 345 pins the `StackOverflowError` and is meant to turn red when the decision is implemented (**re-read** the Javadoc 336-346); needs the owner's decision (L3-1) |
| 3(c) L3-11 history walk under clock skew and its cost | settled for a linear branch, cost reported | `DeadlinesTest.enteringInstantUnderSkew` 504 holds for a linear working branch; a merge topology is untested (L3-7); the cost is L3-2 below |
| 3(d) L3-12 a throwing `CatalogResolver` on a changed save | settled by a test | `TypedLinkCheckTest.throwingResolverOnChangedSave` pins the passed-on `FAILED`, the detail `<target>: step: java.lang.IllegalStateException` and no message in logs (the leaf's report) |
| 4 test gaps L2-1 to L2-7, the GDR-FORMS-6 wording | shipped-as-specified, two tests are weak | L2-1 `danglingLinksAtEveryLocation` 361 covers `anyOf`/`oneOf`, `items`, `$dynamicRef` and a split part, the retired-entry assertion is a tautology (L2-5); L2-2 the scripted loser `ConcurrentNumberingTest` 197; L2-3 `DataNodeTest`; L2-4 `NestingDepthTest`; L2-5 `KindConfigurationTest`; L2-6 `SchemaValidatorPreparationTest` 127; L2-7 `fragmentOverTheBlobLimit` asserts `PassedOn(FAILED)`; GDR-FORMS-6 and `doc/README.adoc` 148 say the entering instant comes from the history of the state |

Added-unplanned: `TransitionSave.checkResumed` / `TransitionStep.checkSaved` (a resumed release now validates the tip, checks links and `required`, and regenerates the output; added in review rounds, tests
`resumedReleaseChecksRequired`, `resumedReleaseOfCompleteTipReleasesIt`); `Workflow.java` (Javadoc only); `ScriptedOperations` (a test double for the scripted loser and the fetch count); `AGENTS.md` 155-162 states
the ancestry rule, the numbered-entry rule and `Result.NotPerformed.allocatedKey()` and matches the code (the leaf's report). No `.plan/project-architecture` file is in the diff (the architecture commit named in the PR
body was dropped before the merge, as the landing reports). One consequence of the checked resume the specification states: whoever retries releases the tip as it stands, an amendment made by another user after approval
included, under the retrier's attestation.

## Three-Layer Analysis

The landing was read on three layers by one read-only `execution-context-level-3` leaf on the `orchestrator.analyze` surface (resolved level `level-3`, source `plan.effort`), with its own context. The reading is
**by reading, no build, no test run, no write**. The orchestrator re-read the points marked **re-read** at their `file:line` in `100cbde` (the leaf's lines held, within one or two lines in `TransitionSave`); every other
point is the leaf's report, recorded as a lead.

- **Dispatch:** one read-only leaf per landing — reason: 27 changed files (2,156 insertions) in the resume, numbering and deadline code of `git-forms`, with a commit-ancestry rule and a review history of four rounds, is the depth the dispatch rule exists for.
- **Verdict:** layer 1 findings (two minors, one info, one not shown); layer 2 findings (one major as the leaf rated it, four minors, infos); layer 3 findings — **no blocker, no major**, six minors, the rest info / not shown by reading.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The spec's recommendation "second parent or ancestor" is weaker than the rule shipped: `isMergedInto(commit, tip)` is true for ancestors too, so the shipped rule is a superset, and it also covers a release commit onto an absent `main` whose only parent is the saved tip. The premise is sound, the implementation stronger than its wording | checked | confirms | the leaf's report (`git-forms.adoc` 740); the call site `TransitionContext` 279 **re-read** |
| L1-2 | The Done-when "each new test fails when the behaviour it names is broken, shown by a mutation the PR names" and "a test that fails at the base commit" cannot be met from the lane's own evidence: the squash message names no mutation and says "Failing-first at base `0f52e81` was shown by reading the old code, not by running the tests". The same shape as PLAN-25 L1-2: a Done-when that asks for a run the lane does not make | checked | refutes | **re-read** the squash message of `100cbde` (lines 112-115); no line names a mutation |
| L1-3 | The L3-5 decision is attributed to "the owner's decision" in the Javadoc and to "the operator's decision" in the specification; the spec said only "decide with the owner", and no record of a decision is in the repository. Effect: one corrupt document pushed by any writer blocks the deadline listing of the whole kind | not_shown_by_reading | none | **re-read** `Deadlines` 162-165 ("by the owner's decision"); the specification text (~883) is the leaf's report |

**Layer 1 verdict:** findings — 2 minors (L1-1 as info of strength, L1-2 minor), 1 info (L1-3). The spec is of a shipped plan; its claim labels were settled at cleanup and stand (a launched plan's spec is frozen
and archived), so no verdict is persisted from this layer.

### Layer 2 — Implemented

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L2-1 | The lane's `deliverables_met=4` is overstated on two Done-when criteria: failing-at-base was shown by reading only and no mutation is named (the leaf rated this major; the orchestrator reads it as a process-evidence gap of the lane, not a defect of the merged code) | checked, refutes | **re-read** the squash message (112-115, no "mutation" anywhere) |
| L2-2 | The squash message carries CodeRabbit's auto-generated "Summary by CodeRabbit" block, a `Co-authored-by: Claude Opus 5.5` trailer, "2584 tests" (the final run had 2623) and an unchecked "Manual testing" box | checked, confirms | **re-read** lines 9, 112-115, 122, 148-149 of the message |
| L2-3 | A release of version 1 whose tag is missing (spec 1(a)) is covered only if a pre-existing retry test does it; the new parameter rows break version 2 | not_shown_by_reading | the leaf could not confirm it from the diff |
| L2-4 | `DeadlinesTest.historyWalkCost` measures a replica: `pagedReads` re-implements the paging loop on `RepositoryReader` and asserts `[2, 33, 213]` against its own copy, in matched commits, so a change of `Deadlines.entered` is noticed only by the correctness assertion | checked, refutes | **re-read** `DeadlinesTest` 570-580 |
| L2-5 | `TypedLinkCheckTest` 322 asserts `catalog.retired("legacy")`, which asks the fixture's own map (`TeamCatalog.retired` 138); `resolve` returns a plain boolean identical to the old lambda, so the product cannot see "retired"; the five link locations are real | checked, refutes | **re-read** `TypedLinkCheckTest` 318-326 and 136-140 |
| L2-6 | `NotPerformed` is a public record that gained a third component (`allocatedKey`), the two-argument constructor is kept; a consumer pattern `NotPerformed(var o, var r)` no longer compiles. Acceptable before the first release; worth knowing for Audit-Notary | checked, none | the leaf's report (`DocumentTransitions` 481) |
| L2-7 | `DataNodeTest` 341 and the `NestingDepthTest` / `DeadlinesTest` figures are printed with `System.out`, which may draw a Sonar S106 finding; the allocation test is skipped silently without per-thread allocation support | not_shown_by_reading | the leaf's report |
| L2-8 | `NestingDepthTest` 345 pins L3-10 by asserting the defect and depends on the default thread stack and the JIT state of a shared surefire JVM; the 23-against-127 margin makes flakiness unlikely | not_shown_by_reading | the leaf's report; the Javadoc 336-346 **re-read** |

**Layer 2 verdict:** the four deliverables trace to code and to tests that can fail; findings — 1 major as rated by the leaf (L2-1, process evidence), 3 minors (L2-3 to L2-5), infos (L2-6 to L2-8).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `SchemaValidator.validate` (inside `dev.harrel:json-schema` 1.9.1) with `StoreEvents.rethrowIfFatal` 222-231 | a document nested 128 levels under a schema with a chain of 127 in-place references | `StackOverflowError` is a `VirtualMachineError`, which the store's isolation rule rethrows, so a save or release propagates an `Error` out of `writer.save` where the project rule says results (the lane reported the defect, did not fix it; it needs the owner's decision: bound depth x chain at parse, validate on a larger stack, or change the library). **Re-read:** the rethrow rule; that the throw reaches `writer.save` is the leaf's trace | minor |
| L3-2 | `RepositoryReader.history` 257-289 (`git-core`), used by `Deadlines.entered` and `TransitionContext.enteredFrom` 253 | a document whose file changed fewer than the page size (16) times | the walk has no tree filter and visits the whole ancestry, `main`'s release merges included, on every due document and once per resumed release; the limit counts only matching commits; cost grows with documents x ancestry; the merged cost claim ("about twice the run") is in matched commits, not walked commits or time. **Re-read:** the loop and the comment at 266-267; timing not shown by reading. A fix is in `git-core` (read-only for PLAN-29; PLAN-24 is running and frozen) | minor |
| L3-3 | `TransitionContext.latestReleaseHolds` 289 | a numbered entry whose cycle is byte-identical to the highest release version | reads as released, so the retry is `TRANSITION_REFUSED` with no way to release; pinned by `numberedEntryComparedWithHighestRelease` 549 and stated in GDR-FORMS-5. The landing's blocker for `git-store` is accurate: `DocumentRelease` should record the released source commit (a trailer of the release commit or in the tag), because the release commit of a numbered entry has one parent. **Re-read:** the byte comparison | minor (documented limit, needs `git-store`) |
| L3-4 | `KindConfiguration.normalisedRemote` 328; `git-forms.adoc` 158 | two aliases for one repository spelled as a relative and an absolute path, with `//` or `..` segments, through a symbolic link, by a host alias, or as `https` against `ssh` | the key does not conflate them, so the duplicate-collection check passes and the aliases share a branch namespace; the specification says "however each spells the remote", which outruns the mechanism. Over-conflation is on purpose (the path is lower-cased and `.git` stripped even for local paths, where `/srv/x` and `/srv/x.git` can be distinct directories; the safe direction, documented). No leniency in the unsafe direction for case, default port, `.git`, trailing slash, scp-like, file URL, `#` in a plain path and trailing space. **Re-read:** the key's code and Javadoc (300-345) and the sentence at `git-forms.adoc` 158 | minor |
| L3-5 | `SchemaValidatorPreparationTest` 116; `git-forms.adoc` 63 | n/a | a new `@SuppressWarnings("unchecked")` in a test, while the specification says "The code of `git-forms` holds no `@SuppressWarnings`, its tests included" and the paragraph was edited in this PR (marker count Four to Six); the sentence was already false for `main` (`DataNode`, `LinkTargets`, `TransitionRunner`, `TransitionStep`). **Re-read:** the annotation and the sentence | minor (rule) |
| L3-6 | `Deadlines.due` 167-182 | one undecodable `document.yaml` | the whole listing ends with the key named; a deliberate availability trade-off (L1-3), correct as documented and tested | minor |
| L3-7 | `Deadlines` 245 (`entered`) and `TransitionContext.anyReleaseContains` 279 | a merge topology interleaving commits under commit-time skew; a saved tip rewritten or a force-pushed branch | `history` orders by commit time, so a merge could misplace the run boundary (no test covers a merge); a rewritten tip is contained in no tag, so the same content is released again as the next version (untested and unstated); one `RevWalk` per release tag | info, not shown |

Points the leaf checked, **re-read** by the orchestrator: the ancestry rule and the missing-tag and ancestor-tag paths by reading of `unreleasedTip` / `anyReleaseContains`, the numbered rule, the history-based `enteredFrom`, the
allocated-key plumbing in `TransitionSave.release`, `TransitionRunner.resume` (verify before fetch), `normalisedRemote`, the squash message, and the three test sites above. Points recorded as the leaf's report only: the test
bodies of `DocumentTransitionsReleaseRetryTest`, `ConcurrentNumberingTest`, `DeadlineBoundariesTest` and `IdentityVerificationTest`, `Deadlines` 306-320 and 359, the `DocumentTransitions` 481 record, `git-forms.adoc` 740 and ~883,
and the claim that the throw of L3-1 reaches `writer.save`.

**Layer 3 not shown by reading:** the timing of the history walk, the merge-topology and rewritten-tip behaviour (L3-7), the flakiness of the L3-10 pin, that the new tests fail at the base commit, `verify` (2623 tests per the lane) and the Sonar count.

**Layer 3 verdict:** findings — 6 minors (L3-1 to L3-6), 1 info (L3-7). L3-1 (an `Error` out of `save`) and L3-3 (a `git-store` change for the numbered entry) are reported to the operator in this turn and are not fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` | expected outcomes are results, not exceptions (GDR-GEN-3) | **deviates** | L3-1: an `Error` leaves `save` at depth 128 under a long in-place chain; every other new path returns a result (unreadable fetched tip `MALFORMED`, history failures passed on, `checkResumed` to `FAILED`) |
| `AGENTS.md` | Javadoc on every public type and method | conforms | `NotPerformed`, its constructor and `allocatedKey` documented; `Deadlines.due` Javadoc updated |
| `AGENTS.md` | no dependency without the owner's approval | conforms | `git-forms/pom.xml` adds `--add-modules jdk.management` and `--add-reads` to the test compilation, no `<dependency>` (**re-read**) |
| `AGENTS.md` | `git-store`, `git-core`, `git-timestamp`, `git-testing` stay read-only | conforms | the diff is confined to `git-forms`, `AGENTS.md` and `doc/` (**re-read** the stat) |
| `git-forms.adoc` 63 | the code of `git-forms` holds no `@SuppressWarnings`, its tests included | **deviates** | L3-5 (**re-read**) |
| GDR-NFR-3 | no secret, subject or name in a result detail, log or commit metadata | conforms | details name key paths and ids only; `assertNoValue` and the log-text checks cover the new details; the remote key is used only for comparison (the leaf's report) |
| GDR-FORMS-2 | blob bound 16 MiB, nesting 128 | conforms | `enteredFrom` and `checkSaved` read through the bounded `CloneReader.readAt`; the nesting limit is unchanged and L3-1 is the open overflow |
| `CLAUDE.md` | name the JGit version a claim was checked against | conforms | `CloneReader.contains`, `normalisedRemote` and the specification name JGit 7.8.1 (**re-read** the Javadoc 300-345); `isMergedInto` under commit-time skew is untested |
| spec | list-in-sync tests and requirement numbers without a gap | not_shown_by_reading | no GDR number added or removed (GDR-FORMS-1 to 9 unchanged); `FormsOutcomeSpecificationTest` not run |
| spec | each behaviour fix has a test that fails at the base, a mutation named, `verify` green, Sonar `0` | not_shown_by_reading | L1-2 / L2-1: the lane states failing-first was shown by reading and names no mutation |

## Metrics and Anomalies

- Tokens: 28,767,136 (the landing's measured total, a floor: the finalize accumulator over-counts by about 11k; the lane's retrospective reports 7.9M dispatched tokens against a 2.0M error anchor for the bucket, finalize 4.24M, 54%; the two figures count different things and are not reconciled here).
- Duration: 48,507 s (about 13.5 hours of wall time), 171 minutes of worked time against a 150-minute anchor.
- Anomalies: two loop-backs to execute on review-bot findings re-fired eight finalize steps each (every review step ran as `round_kind: full` although the second loop-back changed one commit of seven files); the host backgrounded a 180 s review-bot wait
  (`review_bot_buffer_seconds` lowered to 120); two baseline drifts of `origin/main` cost one extra execute dispatch each (the first conflicted only in derived `.plan/project-architecture` files, the second only in ledger paths); the
  CodeRabbit allowance ran out and PR #91 was replaced by #92; `Grep` was denied to the leaves; three argparse rejections (`architecture search --path`, `qgate query` twice, `get-deliverable --number`); every dispatch-boundary row was recorded without a step key.
  The 16 candidate lessons are disposed of (see Follow-Ups).
- The landing's own residue: the `create-pr` step record still says `#91`; the PR body names a dropped architecture commit and quotes 2584 tests (2623 ran); the squash message carries the bot summary (the merge queue offers no per-merge message override); the token total is a floor; `effort` and the two review-body counts are `unknown`.

## Routing and Merge Behavior

- Review: CodeRabbit (inline findings of two rounds, replied to and resolved; its included review allowance was used up before the last head). **Re-read at 2026-12-01T09:10Z:** `runbook_lane review-gate --pr-number 92` reports
  `unresolved_review_threads: 0` (the landing's `0` stands) and `review_body_findings_total: 8` (the landing reports `unknown`: no finalize step records it, so there is nothing to contradict); `review_body_findings_handled: 0` is not re-verified (the
  dispositions live in the run's progress file, which this analysis did not read; the triage comment of the lane on the PR disposes the summary comments). Every provider record read (the latest inline `updated_at` 2026-11-30T22:52:55Z, the walkthrough 22:29:15Z)
  is earlier than the merge (2026-12-01T06:35:31Z), so no later record explains a difference; there is none to explain.
- CI/merge: merged through the merge queue as `100cbde` (PR state `merged`).
- Sonar: the landing reports `sonar_open_new_issues=0`; **not re-read** in this analysis (the read is `undecidable` on a merged pull request, `head_revision_unavailable`, as for PLAN-25 and PLAN-28), so the measured zero is neither confirmed nor contradicted.
- Collision: PLAN-29 ran beside PLAN-25 and PLAN-24 on `AGENTS.md` and `general.adoc` (accepted by the operator at the emit). PLAN-25 merged first; PLAN-29's two baseline drifts conflicted only in derived `.plan/project-architecture` files and ledger paths,
  no declared surface; PLAN-29 changed `AGENTS.md` (6 lines), which PLAN-24 (still running) will rebase onto `100cbde`. No collision on a declared surface is known.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-29 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-29 --field pr --value 92`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-29 --field landing --value landings/PLAN-29.md`
- [x] row `plan_marshall_plan_id` stamped — `plan-29-forms-hardening-2`
- [x] epic.md narrative reconciled (Queue annotations, Decisions, Open Defects; the PLAN-14 and PLAN-28 entries updated)
- [x] the 16 candidate lessons of the plan disposed of (see `lessons-moved.md` § "Drain of 2026-12-01 (PLAN-29)")
- [x] incomplete landing recorded as an Open Defect (`complete: false`)
- [x] resume anchor updated; `queue-view.md` regenerated; the pair archived (`archive-plan`) after the message was consumed

## Follow-Ups

- **L3-1** (the `StackOverflowError` of L3-10) needs the owner's decision between three options (a bound on depth x chain at parse, validation on a larger stack, a change of `dev.harrel:json-schema`); reported to the operator in this turn, staged only on the operator's word.
- **L3-3** (record the released source commit) is a `git-store` change; it belongs with the `git-store` leftovers of PLAN-25 (L3-1 to L3-4, L2-1 to L2-5) in one container plan, staged only on the operator's word, as the open item already states.
- **L3-2** (the history walk visits the whole ancestry) is a `git-core` change; PLAN-24 is running and frozen, so it waits for a later `git-core` plan.
- **L3-4**, **L3-5**, **L2-4**, **L2-5** and **L2-3** are `git-forms` corrections (the wording "however each spells the remote", the `@SuppressWarnings` sentence, the replica cost test, the tautological retired-entry assertion, the missing-tag test); PLAN-27 does not fit them by content (stages), so
  they wait for the operator's word like the other `git-forms` leftovers (PLAN-28 L3-1, L3-2, L3-6 and the `Auth-Method: mfa` fixtures).
- **L1-2 / L2-1** recurs from PLAN-25 L1-2: a Done-when that asks for a failing-at-base run or a named mutation which the lane does not make. The next spec that carries this clause should say how the lane evidences it (or drop it); PLAN-27's Done-when does not carry it.
- PLAN-28's layer-3 finding L3-3 (the verifier runs after `writer.fetch()` on a resumed release) is resolved by this landing (`TransitionRunner.resume` verifies before it fetches, **re-read**).
- Consumer note for Audit-Notary: `DocumentTransitions.Result.NotPerformed` gained the component `allocatedKey` (L2-6).
