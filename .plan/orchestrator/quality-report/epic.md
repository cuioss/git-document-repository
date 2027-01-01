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

- PLAN-01, PLAN-05, PLAN-07 — ready when PLAN-64, PLAN-65 and PLAN-66 of `libraries-iteration-2` have landed; each names which of them it needs.
- PLAN-09 — shares no code with the running plans; the first that can start.
- PLAN-04, PLAN-10 — the last two; PLAN-10 rewrites documents above all modules, so it follows the modules.
- Cross-epic waits are stated in prose in each spec: the field `Depends on` resolves ids of this epic only.

## Questions for the owner

Left out of every plan; each needs a word or a setting of the owner:

- SEC-A-1 — limit the wait for the transport lock? Recommended: accept the documented limit.
- SEC-B-5 — a setting that refuses a finalize over an unverified commit? Recommended: not now.
- FORMS-C-4 — shall a template placeholder refuse a line feed? Recommended: no.
- SEC-D-6 — may dependency updates merge without a person? Recommended: not for JGit, snakeyaml-engine, json-schema, cui-http, the parent POM and plugins.
- BUILD-6 — require resolved review threads (GitHub setting)? Recommended: yes. Not read again on the server.
- SEC-D-7/1 — switch on secret scanning and push protection (GitHub setting)? Recommended: yes. Not read again on the server.
- SEC-D-7/2 — an SBOM and a build attestation? Recommended: in the parent POM, not here.

Asked by the plan that needs the answer: FORMS-C-9 (PLAN-07), MSG-18 (PLAN-08), MSG-14 (PLAN-09), DOCS-18, DOCS-23, TEST-4 and SEC-C-8 (PLAN-10).

## Decisions

- 2027-01-01 — Ten plans along the modules, not along causes: a cause crosses modules, and plans cut by cause would share files. Operator: at most 10 plans, at most 80 files each, 3 in parallel.
- 2027-01-01 — The specs hold many findings in four or five deliverables. Accepted above the usual size: nearly all are low, and a plan is estimated at 30 to 60 files.
- 2027-01-01 — Three checks that several modules copy (path, colliding names, direction characters) are built once, in PLAN-01; the other plans call them.
- 2027-01-01 — `git-store` has three plans in sequence (PLAN-05, 03, 04), because they share its design and usage guide.

## Open Defects

- `doc/duties.adoc` links into `doc/quality-report/` at three places. They dangle from the land that carries the move until PLAN-01 has landed. — the move of 2027-01-01

## Watches

- PLAN-65 of `libraries-iteration-2` writes `*Fixed:*` lines into `doc/quality-report/`, and PLAN-64 and PLAN-66 are told to. Git follows the rename in a merge; check after each of the three landings that the lines arrived in `quality-report/` and that `doc/quality-report/` did not come back.
- FORMS-A-5 (PLAN-64) and FORMS-C-16, MSG-5 (PLAN-66) count as in flight on the word of their specs. Check them at those landings.
