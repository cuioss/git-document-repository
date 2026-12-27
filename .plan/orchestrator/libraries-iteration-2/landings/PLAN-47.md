# Landing analysis: PLAN-47, the name and the memberships of a bound entry can change

epic: libraries-iteration-2
workstream: WS-06
pr: #275

- Pull request: #275, merged through the merge queue as `342a1c10` on 2026-12-27 15:07 UTC (parent `c1d5526a`, head `6328c489`, 21 files,
  +1440 / −133, one PR).
- Run: `/land-spec`, runbook lane `rb-47-name-and-memberships-change`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-47-name-and-memberships-change-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: on the merge commit `build (25)`, `build (27)`, `sonar-build`, `deploy-snapshot`, `conclusion` and Scorecard
  pass. `review-gate` reads 3 body findings as not handled, the known reading after a merge; the message says all were. The lane's Sonar `0`
  and its coverage of new code (97.3 %) are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The write | shipped-as-specified; all four recommendations taken by the owner | `GitPersonDirectory.saveNameAndMemberships` and its overload with tags; `NameAndMembershipsWriteTest`, `ErasedAuthorTest` |
| 2 | What follows from a changed membership | shipped; search, resolution and erasure by tests, tasks and recipients by reading | `shouldAnswerTheNewHoldersOnEveryInstance`, `shouldEraseWithTheNewMemberships`; `WorkflowTasks:173` asks the directory on every call |
| 3 | What PLAN-44 left | shipped-as-specified | `SubjectHashText.opensBlockText`, `SubjectHashTextTest`; `CatalogEntryTagsTest`; design and `*Fixed:*` line of DIR-A-1 |
| 4 | Documents | shipped-as-specified | GDR-DIR-2, 5, 7 with design, usage, concept, diagram, ADR 0013, `AGENTS.md`, Javadoc |

## Three-Layer Analysis

Read by the orchestrator: every changed source and document and the new tests, by reading only. Verdict: **no blocker, no major.**

### Layer 1 — Specified

- What Audit Notary asked for is met: one attested write of name, memberships and tags, by the person or an administrator, the pseudonym,
  the subject hash and `since` stay, and the result is the date of the confirmation.

### Layer 2 — Implemented

- Each refusal has a test before the save and on the tip of an attempt, with a control that `main` moved in between.

### Layer 3 — Correct

- The write sets its keys onto the entry of the tip, so a change of another field made meanwhile stays; the date it answers is the one of
  the tip the save was made on.
- No detail, log line or commit message carries a name or a membership; the test plants values and searches all three.

## Minors

- m1 The write makes an open finding weightier: `git-forms/doc/extending.adoc:79` still advises deciding a right from the memberships of
  the person (SEC-C-1), and a person can now change the own ones alone. The usage guide of `git-directory` warns; the guide of `git-forms`
  does not. PLAN-49.
- Record only: no test in `git-messaging-inbox` or `git-forms` changes a membership; `DirectorySecretsTest` does not list the new write, whose
  own test covers it; `create` takes no membership while this write requires one (disclosed).

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Four questions on the write, one on the version skew of the executor.
- `6328c489`, documents and a split test, had no second review. Sourcery reviewed nothing.

## Routing and Merge Behavior

- One pull request through the merge queue, beside PLAN-46. `main` moved once (#274). No collision reported.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-47: `shipped`, `pr` = `#275`, `landing` = `landings/PLAN-47.md`; message archived; row and spec archived.
- WS-06 has no live plan again.

## Follow-Ups

- PLAN-49: m1. The operator tells Audit Notary that the write exists (`handover-audit-notary.md` is the operator's).
