# PLAN-05: `git-timestamp` leftovers

epic: libraries-iteration-2
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings of the first epic for `git-timestamp`. One container plan per module, as the first epic decided (HO-5 of `.plan/archived-orchestrators/libraries-initial-implementation/epic.md`). The items are decided; this
plan implements them, each with a test that fails without the fix, and updates the module's design and guides.

## Deliverables

1. **PLAN-26's findings.** Entry "PLAN-26's layer-3 and layer-2 findings" and `landings/PLAN-26.md`; HO-1 retired the PLAN-17 items (do not redo them). Also the two untested branches PLAN-35 left in `TimeStampTokens`: the `CertificateParsingException` path of `namesSigner` and the `Der.DerException` branch of the subjectAltName pre-check (543) (first epic's `landings/PLAN-35.md`, routed by its HO-22).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **EasyMock and log test (HO-12, HO-16).** For `git-timestamp`; the in-process `HttpsServer` authority stays.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer

## Standing Constraints

- **Source of every item:** `.plan/archived-orchestrators/libraries-initial-implementation/epic.md` (§ Decisions "handle-open 2026-12-07" for HO-n, § Open Defects for the
  named entries) and `.plan/archived-orchestrators/libraries-initial-implementation/landings/PLAN-NN.md`. Read the entry, **re-verify each item at the plan's own base**: an item
  already fixed (PLAN-35-exception-handling touched every module) is reported as such in the PR body, not redone; an item
  whose premise no longer holds is reported, not forced.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception, e.g. `IllegalStateException(e)`)
  is fine. Catch only the specific exceptions that are expected outcomes and document what propagates.
- **Owner decisions are applied, not re-asked** (HO-n are decided). A finding that needs a decision the ledger does not
  hold is put to the owner through the question tool, never decided by the plan.
- **EasyMock** is approved in test scope for `git-store`, `git-forms`, `git-timestamp`, `git-directory` (HO-12): declare
  it as `git-core/pom.xml` does (version from `cui-java-parent`, an approval comment of 2026-12-07) and convert the
  hand-written test doubles where EasyMock fits; real in-process stand-ins (the `HttpsServer` authority, the
  `git-testing` fixtures) stay.
- **Log-message holder test** (HO-16): one plain code test over the module's `LogRecord` holder — identifiers unique and
  each within its level's range. It reads no document.
- **No test verifies a document** (owner, 2026-12-04). Requirements change only on the owner's word; design and guides
  follow the code in the same deliverable, written to the rules of PLAN-01 (`doc/README.adoc` style section).
- `AGENTS.md`: edit only this module's "Current state" paragraph (split per module by PLAN-01).
- No dependency beyond the approved EasyMock without the owner; do not touch `.github/project.yml`. Build through the
  canonical commands in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- Every carried item is listed in the PR body as fixed (with its test), already fixed at the base, or no longer valid
  (with the evidence).
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19).
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the items and their decisions are recorded in `.plan/archived-orchestrators/libraries-initial-implementation/epic.md` at `5a1ec57` (§ Decisions "handle-open
  2026-12-07", § Open Defects).
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: archived epic.md Open Defects line 247, handle-open over 24 items 2026-12-07 line 215
- HYPOTHESIS: line numbers cited are those of `cb00a8b`; PLAN-35 and PLAN-01 will have moved them.
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: 47 main-source files changed cb00a8b..a6d44c3, so cited lines have moved; the plan re-reads them

## Expected Surface

- HYPOTHESIS: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/`
- HYPOTHESIS: `git-timestamp/src/test/java/de/cuioss/git/document/timestamp/`
- HYPOTHESIS: `git-timestamp/pom.xml`
- HYPOTHESIS: `git-timestamp/doc/`
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-01
- Waits for the first epic's PLAN-35-exception-handling to land. Overlaps with: the other container plans only on
  `AGENTS.md` (separate per-module paragraphs after PLAN-01).

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-05-timestamp-leftovers.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
