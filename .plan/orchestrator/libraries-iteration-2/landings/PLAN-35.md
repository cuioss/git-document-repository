# Landing analysis: PLAN-35, one bad input stops nobody else

epic: libraries-iteration-2
workstream: WS-08
pr: #262

- Pull request: #262, merged through the merge queue as `458e3c72` on 2026-12-26 22:21 UTC (parent `8abcba39`, head
  `ab9260e9`, 64 files, +3729 / −422, one PR).
- Run: `/land-spec`, runbook lane `rb-35-one-bad-input-stops-nobody`, Opus 5.6, effort not named, plugin 0.1.2338 (lane
  0.1.2342). Landing message `rb-35-one-bad-input-stops-nobody-001` (landing-check: complete except `total_tokens`, sent as
  `unknown`).
- Re-read after the merge: 0 unresolved threads; on the merge commit `build (25)`, `build (27)`, `sonar-build`,
  `deploy-snapshot`, `conclusion` and Scorecard pass. `review-gate` counts 8 review-body findings, as the lane does, and reads 0
  as handled after the merge, so the lane's `8 of 8` is not re-verified, nor is its Sonar `0`.
- Plan profile: `consolidating`. The row was set to `shipped` before this analysis, on the merge alone, so that PLAN-43 could start.

## Deliverable Fidelity vs Spec

`C/` = `git-core/src/main/java/de/cuioss/git/document/core/`, `S/` = `git-store/src/main/java/de/cuioss/git/document/store/`,
`F/` = `git-forms/src/main/java/de/cuioss/git/document/forms/`; at `458e3c72`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A bounded walk over a tree (SEC-D-1) | shipped; more than the spec: written and merged trees are bounded, and a tree that cannot be read holds its branch too; M2 | `C/TreeBound.java`, `C/BoundedTreeWalk.java`, `S/BoundedTrees.java`; `TreeBoundTest`, `OversizedTreeTest.java:150` |
| 2 | One commit or branch stops no other branch (STORE-D-1) | shipped-as-specified | `S/SignatureVerification.java:635`, `S/BranchHold.java:478`; `BranchHoldTest.java:1746`, `:1790`, `SignatureVerificationTest.java:448` |
| 3 | The YAML reader of `git-forms` (FORMS-B-1, NEW-FORMS-B-1) | shipped-as-specified | `F/YamlReader.java:138`, `:188`; `YamlReaderTest.java:310`, `:342` |
| 4 | A `pattern` has a budget (FORMS-B-2) | shipped for `validate`; for `required` the violation is not always at the field: M1 | `F/MatchBudget.java`, `F/BoundedPatterns.java`; `PatternLimitsTest` |
| 5 | Documents | shipped, with the minors below | requirements, designs, guides, `LogMessages.adoc`, `AGENTS.md`, five `*Fixed:*` lines |

Every touched file is explained by a deliverable; none lies in the excluded modules or in the package `worktrees`.

## Three-Layer Analysis

Two read-only leaves (`execution-context-level-3`, `orchestrator.analyze`), one for `git-core` and `git-store`, one for `git-forms`; by
reading only, no write reported. Verdict: **layer 1 sound; layer 2 implemented but for M1; layer 3 no blocker, two majors.** The
orchestrator re-read both majors and every routed minor at their lines, for M1 also the source of json-schema 1.9.1.

### Layer 1 — Specified

- The premises held at the parent. The hypothesis is settled: the validator takes an own evaluator of `pattern`
  (`ValidatorFactory.withEvaluatorFactory`).
- One sentence of the re-grounding is not true of the code as built: a lookup of one path runs on the bounded walk as well
  (`C/RepositoryReader.java:1227`).

### Layer 2 — Implemented

- The Done-when conditions a reading can settle are met by tests that can fail, but for the refusal of a value inside a sub-schema
  `required` applies, which no test has (M1).
- The owner answered two questions: 200,000 entries and 64 levels as a constant; a branch with such a tree is always held.

### Layer 3 — Correct

No wrong `OK`, no wrong release of a hold, no lost draft and no better verdict for a signature was found.

- **M1 (major): a refused match loses its place while mandatory fields are checked.** `F/EvaluatedLocations.java:207` hands the
  validator `DataNode.at(value, pointer)`; `Validator.validate(URI, JsonNode)` of json-schema 1.9.1 wraps the node again
  (`Validator.java:136`), and `F/DataNode.java:456` gives the wrapped node the empty pointer. A refusal (a text above 4,096 characters, or
  a match above the budget) is recorded relative to the sub-value. Reached by the completion of a stage
  (`F/TransitionStep.java:547`, `F/StageChecks.java:208`), before the validation that would name the right place. It needs a schema with
  `required` below `unevaluatedProperties` or `unevaluatedItems` beside an applied schema with a `pattern`. Effects:
  (a) the finding names the wrong field, and several refusals can fall together; (b) `FormSchema.named` looks for the mark
  `gdr-personal` at the wrong place, so a finding can carry a key of a marked map (against GDR-FORMS-21); (c) with a list at the root
  under the same name `Integer.parseInt` (`F/SchemaFields.java:195`) throws a `NumberFormatException` out of `required`. No document
  says so.
- **M2 (major, far away): anchor notes are written without a bound and read with one.** `S/AnchorNotes.java:322` walks the notes tree on
  the bounded walk since #262; `GitNotes.write` measures nothing (`C/GitNotes.java:211-215`). Above 200,000 entries, one per anchored
  subject and one per fan-out directory, every due check and `VerifyAnchors` fail for good, with proofs that are intact. The limits of the
  usage guide speak of branches only.

### Conformance to the Project's Own Rules

Deviations: a `NumberFormatException` for data of a user (M1); a key in a marked field (M1); two test helpers declare
`throws Exception` (`TreeBoundTest.java:74`, `:79`); one sentence of history (`git-forms/doc/design.adoc:499`). Everything else conforms.

## Minors

- m1 `git-store/doc/usage.adoc:630-631` and `doc/requirements/git-store.adoc:467`: "every other branch is … finalized" is not true while
  `main` is held: every finalize is refused then (`S/DocumentFinalization.java:383-390`), as `:454` says. PLAN-46.
- m2 `doc/quality-report/security-input.adoc` (SEC-D-1): "every tree walk ends above …" names nothing that is left (notes map, working
  trees, `MainTip`). PLAN-46.
- m3 `git-forms/doc/usage.adoc:728`, `git-forms/doc/design.adoc:605`, Javadoc `F/StageChecks.java:176`: `required` can also be
  `Invalid`. PLAN-46.
- m4 `C/RepositoryReader.java:1653` (`history`) and `AGENTS.md` (`blame` follows renames) do not name the bound. PLAN-46.
- m5 A commit above the bound that stays in the history of a collection ends `ListDocuments` with exit code 2 for good, also after the hold
  is released (`F/ListDocuments.java:515`); no document says so, and no test walks such a tree there or in `CloneReader`. PLAN-46.
- m6 The limit of 4,096 characters also makes an application catalog entry invalid (`CatalogSnapshot.java:230-232`); no document of
  `git-directory` says so. PLAN-47.
- m7 `OversizedTreeTest.ownCommitRefused` does not assert that the draft is kept, which the design cites it for. PLAN-46.
- Record only: each write measures the whole parent tree once more (`C/InCoreWriter.java:177`); `*Fixed:*` rows of the causes in
  `README.adoc` are not marked, which the spec does not ask.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Two questions asked.
- Reviews: a fresh review agent (10 findings), CodeRabbit on `e020158e` and `6fa9a259` (7 inline, 8 in the bodies; 12 fixed, 3 declined).
  `ab9260e9` was seen by no reviewer. Sourcery refused the size.
- For the runbook (plan-marshall's): a rule that bounds what is read has to bound what is written; `java:S1182` against `java:S2975` on a
  `TreeFilter` subclass. M2 is the same gap once more, at the notes.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-41, PLAN-42 and PLAN-44; no collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-35: `shipped`, `pr` = `#262`, `landing` = `landings/PLAN-35.md`; message archived; row and spec archived.
- SEC-D-1, STORE-D-1, FORMS-B-1 (`git-forms`), NEW-FORMS-B-1 (`git-forms`) and FORMS-B-2 are marked in the report. Of the six high findings
  one is open: DIR-A-1 (PLAN-44).
- The operator decided on 2026-12-27: the two majors go into a new fix plan after PLAN-43.

## Follow-Ups

- PLAN-46: M1, M2, m1 to m5, m7. PLAN-47: m6.
- Residue of the lane, no plan: NEW-STORE-D-1 (a commit JGit cannot parse still ends open, fetch, save and finalize).
