# Epic: Findings of the quality report

slug: quality-report

> Hand-written narrative for one epic. The ledger JSON files (`status.json`, the `queue/{PLAN-ID}.json` rows) and
> `resume_anchor.md` are the machine authority. START HERE and the Ordered Queue live in the generated `queue-view.md`.
> The layout contract is `persona-plan-orchestrator/standards/orchestration-model.md`.

## Vision

The quality report (`quality-report/`, a review of the repository at `7169aa74`) has findings that no plan has closed.
The high ones and nearly all medium ones went through WS-08 of `libraries-iteration-2`. This epic closes the rest, by module, so
that up to three plans run at once. It is done when every finding is fixed, refuted, or a limit the owner accepted.

## The report and its verdicts

- `quality-report/` is the report, moved from `doc/quality-report/` on the operator's word (2027-01-01).
- `finding-verdicts.md` holds the verdict on every finding at `436cda02` and the plan that takes it.
- No plan edits the report. At each landing the orchestrator writes the `*Fixed:*` lines from the landing message.

## Queue annotations

- PLAN-09 — shipped 2027-01-02 (#316 `7dded25e`, landings/PLAN-09.md), no blocker. What it left is deliverable 5 of PLAN-08.
- PLAN-01, PLAN-05, PLAN-07 — ready: PLAN-64 (#317), PLAN-65 (#314) and PLAN-66 (#315) of `libraries-iteration-2` have landed.
- PLAN-01 and PLAN-05 share four files: `doc/duties.adoc`, `doc/module-reference.adoc`, `git-store/doc/design.adoc` and `AnchorVerificationTest`. Whoever lands later takes `main` in.
- PLAN-04, PLAN-10 — the last two; PLAN-10 rewrites documents above all modules, so it follows the modules.

## Questions for the owner

- SEC-D-6 — may dependency updates merge without a person? Recommended: not for JGit, snakeyaml-engine, json-schema, cui-http, the parent POM and plugins. #287 (the Maven wrapper) is open and carries the label `automerge`.
- BUILD-6 — require resolved review threads (GitHub setting)? Recommended: yes. Read 2027-01-02: `required_review_thread_resolution` is `false`.

Asked by the plan that needs the answer: FORMS-C-9 (PLAN-07), MSG-18 (PLAN-08), DOCS-18, DOCS-23, TEST-4 and SEC-C-8 (PLAN-10).

## Decisions

- 2027-01-01 — Ten plans along the modules, not along causes: a cause crosses modules, and plans cut by cause would share files. Operator: at most 10 plans, at most 80 files each, 3 in parallel.
- 2027-01-01 — The specs hold many findings in four or five deliverables. Accepted above the usual size: nearly all are low, and a plan is estimated at 30 to 60 files.
- 2027-01-01 — Three checks that several modules copy (path, colliding names, direction characters) are built once, in PLAN-01; the other plans call them.
- 2027-01-01 — `git-store` has three plans in sequence (PLAN-05, 03, 04), because they share its design and usage guide.

- 2027-01-02 — **MSG-14: attachments of messages are wanted** (owner, in the run of PLAN-09). No plan yet, see Watches.
- 2027-01-02 — **handle-open, seven items decided by the orchestrator** (threshold 70, the knob; read at `7dded25e`).
  (1) *SEC-A-1 is an accepted limit* (95): decided on 2026-12-29 in `libraries-iteration-2` (`epic.md`, handle-open (2)); the usage guide of `git-store` states it. No follow-up.
  (2) *SEC-B-5: no setting refuses a finalize over an unverified commit* (95): not chosen by the operator on 2026-12-29 (there, handle-open (3)); a signature can be verified by commit id since #305.
  (3) *SEC-D-7/1 is closed* (97): the GitHub API reads `secret_scanning` and `secret_scanning_push_protection` as `enabled`.
  (4) *FORMS-C-4: a placeholder does not refuse a line feed* (85): `git-forms/doc/usage.adoc:1050-1056` states the effect and the remedy, a `pattern` on the field. No follow-up.
  (5) *SEC-D-7/2: no SBOM plugin in this repository* (80): it belongs in the parent POM, for all projects. The operator can raise it there.
  (6) *The marks of PLAN-64 to PLAN-66 are in the moved report* (95): the lines of #314 and #315 are copied, #317 wrote none, and a trial merge with `main` has no conflict and leaves no file in `doc/quality-report/`.
  (7) *FORMS-A-5, FORMS-C-16 and MSG-5 are closed* (90): `distinct-from` is gone (#317); #315 closed the other two but for one test each, in PLAN-07 and PLAN-08.

## Open Defects

- `doc/duties.adoc` links into `doc/quality-report/` at three places. They dangle from the land that carries the move until PLAN-01 has landed (its deliverable 5). — the move of 2027-01-01

## Watches

- **Attachments of messages are wanted and have no plan** (owner, 2027-01-02). How a body names them and what a channel receives is open (`doc/concepts/messaging.adoc`, _Open Questions_). It is a new feature, not a finding of the report.
