# Landing analysis: PLAN-37, after a rollover the library holds its guarantees itself

epic: libraries-iteration-2
workstream: WS-08
pr: #256

- Pull request: #256, merged through the merge queue as `2f05c866` on 2026-12-26 17:03 UTC (head `8bb64289`, 37 files,
  +2428 / −315, one PR).
- Run: `/land-spec`, runbook lane `rb-37-rollover-guarantees`, Fable 5.2, effort not named, plugin 0.1.2338. Landing
  message `rb-37-rollover-guarantees-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read at 2026-12-26 17:32 UTC, after the merge: 0 unresolved threads; on the merge commit `build (25)`,
  `build (27)`, `sonar-build`, `conclusion` and Scorecard pass. `review-gate` counts 2 review-body findings, the lane 3
  (the gate does not count the architecture context of an inline comment), and reads 0 as handled after the merge, so
  the lane's `3 of 3` is not re-verified. Sonar: the analysed revision is the head `8bb64289`; the count is
  `undecidable` after the merge, so the lane's `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

`F/` = `git-forms/src/main/java/de/cuioss/git/document/forms/`, `S/` = `git-store/src/main/java/de/cuioss/git/document/store/`;
at `2f05c866`.

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | No two entries of an alias receive one number (PLAN-24 M1) | shipped, with M1 | `F/TransitionStep.java:384-401`, `F/TransitionContext.java:204-216`, `F/RunningNumbers.java:223-252`, `:453-494`; `AliasRolloverTest.java:394`, `:434` |
| 2 | The retention listing names the documents of every repository or is refused (PLAN-24 M2) | shipped in part: every Done-when is met, the sentence is not (M2) | `S/AliasDocuments.java:124-137`, `S/StoreIndex.java:452`; `AliasDocumentsTest.java:604`, `:388` |
| 3 | Documents | shipped, with m4 | GDR-FORMS-20, GDR-FORMS-24, GDR-STORE-6, GDR-STORE-31, both guides |
| 4 | Before `main` exists, no save commit counts as a version (PLAN-34 M1) | shipped, by the refusal | `S/SaveMessage.java:77-80`; `FinalizeVersionTest.java:947` |
| 5 | `VerifyFourEyes` can pass after a rollover within one repository (PLAN-34 M2) | shipped-as-specified | `F/PathOption.java:281-296`, `F/VerifyFourEyes.java:305-325`; `VersionRulesTest.java:321`, `:257`, `:283` |

Every file is explained but `.plan/marshal.json`, landed on the operator's word in the run.
`doc/concepts/schema-driven-documents.adoc` is outside the declared surface, and the lane's list does not name it.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only. It reports that one
`git diff` printed the hunk of `.plan/marshal.json` against its instruction, and no write. Verdict: **layer 1 sound;
layer 2 implemented, deliverable 2 in part; layer 3 no blocker, two majors, both disclosed by the guides, and minors.**
The orchestrator re-read M1 and M2 at their lines.

### Layer 1 — Specified

- The five OBSERVED claims held at their commits. The hypothesis on the registry: the transitions held none and can be
  given one (`Definition.within`), as the claim allows.
- The spec said "only the two defects named here" beside five deliverables, a leftover of its first version.

### Layer 2 — Implemented

- Every Done-when a reading can settle is met by a test that can fail.
- The owner's answers are implemented: registry and marker; existing entries keep their saves.
- GDR-FORMS-24 and GDR-STORE-31 were narrowed to what the library does; the lane says so.
- Run-only conditions are not shown by reading; CI is green on the merge commit.

### Layer 3 — Correct

- **M1 (major, disclosed), `F/RunningNumbers.java:304-306`.** `close` records 0 for a repository without a counter file
  whose definition has neither the registry nor an earlier counter, and a closing is final. Input: the first repository
  closed at 2, the second allocated nothing and is closed with such a definition, the third continues the second.
  Effect: `R-001` twice. Against `doc/requirements/git-forms.adoc:511-513`. Disclosed: `git-forms/doc/usage.adoc:967-969`.
- **M2 (major, disclosed), `F/DocumentEntries.java:110-118`, `S/StoreIndex.java:485-489`, `S/DocumentPaths.java:68`.** The
  listing is `OK` with empty keys and an empty `unread` when a contributor answers `null` for a document, or when a
  collection is indexed under another kind than the writer uses. Effect: an operator may delete a repository that holds
  documents. Disclosed: `git-store/doc/usage.adoc:753-757`. Older than this landing; the lane names it as residue 1.
- Sound by reading: a closing and an allocation write the same branch under the lease, so neither overtakes the other;
  no other path allocates; a counter file that is a directory or unreadable loses no counter; the path check compares
  whole segments; `.closed` belongs to no document, so the readers ignore it; no write path with a caller's message
  avoids the refusal of a finalize subject.
- Not shown by reading: a push that loses the lease to a closing and is applied again.

### Conformance to the Project's Own Rules

All rules the leaf could read conform: no broad catch or throw, results for expected outcomes, reads through
`RepositoryReader`, Javadoc on the new public API, `GIT_FORMS-101` in holder and `LogMessages.adoc`, details without
values, no test of a document, no history in documents, no dependency, `.github/project.yml` untouched.

## Minors kept here

- m1 `F/TransitionContext.java:204`: the check before the draft can refuse a number the repository would give, on a
  clone of the later repository that predates its first entry while the earlier counter cannot be read; it repeats
  until something else fetches. Not disclosed. In PLAN-43, deliverable 3.
- m2 `F/RunningNumbers.java:228`: without the registry, `close` does not compare the path of the kind with the path of
  the writer, answers `OK` and leaves the real counter open. In PLAN-43, deliverable 1.
- m3 `AliasRolloverTest.java:477`: no transition test crosses the day of the rollover between the check before the draft
  and the attempt. In PLAN-43, deliverable 3.
- m4 `git-forms/doc/extending.adoc:211`, `design.adoc:3596`: `Earlier.counter` is said to be asked for transitions only;
  `close` asks it too. In PLAN-43, deliverable 3.
- info: a writer other than the store that pushes onto a working branch before `main` exists still puts a finalize
  subject on the chain of `main`; the guide demands protected branches (`git-store/doc/usage.adoc:827-831`). The
  `*Fixed:*` line of STORE-A-13 does not say it.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear.
- Reviews: a fresh review agent in the run (12 findings, 2 major), then CodeRabbit (five threads, three body findings),
  handled in `04c9c3f3`. `04c9c3f3`, the merge `026b4595` and `8bb64289` were seen by no reviewer. Sourcery did not review.
- The owner answered four questions in the run (executor skew, `.plan/marshal.json`, registry and marker, existing
  entries).
- About 1 h 45 min of waiting for the one CodeRabbit review per hour the account gets, shared with the other lanes.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-39, PLAN-40, PLAN-41 and PLAN-42. It merged `main` once (#255,
  #257); no collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-37: `shipped`, `pr` = `#256`, `landing` = `landings/PLAN-37.md`; message archived; row and spec archived.
- The majors of PLAN-24 (M1, M2) and PLAN-34 (M1, M2) are closed; what is left of them is M1 and M2 above.

## Follow-Ups

- **PLAN-43** (operator, 2026-12-26: "Fix plan, after PLAN-35"): M1 and M2, with m1 to m4.
