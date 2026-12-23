# WS-06: Workflow alignment with the application

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

The feature set of document workflows is defined by the Audit-Notary UI (mock at `~/git/Audit-Notary`, `web-mock`,
`web-app`, `doc/specification/rest-api.adoc`). Neither side is released, so each aspect is placed where it belongs
(operator, 2026-12-08: "the feature set is defined by the UI, but we need to decide where something lives sensibly").

Placement rule: **the library owns what must hold for every writer and be verifiable from the repository alone**
(state machine, write-time refusals, evidence in commits, computed deadlines); **the library declares and calls, the
application decides** where the decision needs the application's login or rights (who may, step-up method); **the
application owns presentation and its domain** (lenses, grouping, redirects, domain rules expressed as configuration).

## Scope

- In scope: `git-forms` workflow model, transitions, deadlines, commit evidence; the hand-over list for Audit-Notary
  (`handover-audit-notary.md` in this epic).
- Out of scope: messaging and tasks (WS-04 — release requests and assignment go there); writes to the Audit-Notary
  repository (its own orchestrator).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-15-workflow-format-and-rights | shipped | #212; one workflow format, rights, possible transitions, trailer |
| PLAN-16-workflow-integrity | shipped | #220; frozen state, reopen on save, reviewed revision, four-eyes, deadline rules |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
