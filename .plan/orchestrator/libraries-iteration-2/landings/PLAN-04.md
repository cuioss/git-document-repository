# PLAN-04 landing: `git-forms` leftovers

epic: libraries-iteration-2
workstream: WS-02
PR: cuioss/git-document-repository #155 (`2558a25f`), merged; base `e801c6b8` (51 files, +3393/-618, 30 commits)
message: `forms-leftovers-046.md` (45 candidate lessons before it; `landing-check`: three review counts `unknown`)

## Deliverable fidelity vs spec

| Spec deliverable | Fidelity | Note |
|---|---|---|
| 1 Schema bound | shipped-modified | A flat bound `InPlaceCycles.MAX_IN_PLACE_CHAIN = 11` schemas (not "chain times 128"), refused at parse as `MALFORMED`; `NestingDepthTest` replaces `validateDepthTimesChainOverflows`. |
| 2 Stage definition as a result | shipped-as-specified | `Definition.of` returns `MALFORMED`; the template-mismatch `IllegalArgumentException` stays on purpose (wiring error). |
| 3 Person-field check | shipped-modified | `format: gdr-person`, `TransitionStep.checkPersons`, `LinkFields.entered`; new requirement GDR-FORMS-13; no module edge; `NOTE:` under GDR-GEN-3 removed. |
| 4 Carried findings | shipped-as-specified | Pattern syntax refused at parse; restore text corrected; overtaking draft write is `Conflicting`; cycle check of `after` is linear. |
| 5 EasyMock and log test | shipped-as-specified | `mock()` with `verify()` in four test classes; `GitFormsLogMessagesTest` with a negative control. Hand doubles remain (`TestPersons`, lambdas), listed as "met in part". |

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, reason: 51 files and 3,400 lines of a merged read, separate context). No build.
**Verdict: no blocker. The person check is decided from the attempt's own tip and never names a pseudonym; the five deliverables are met, four with residuals.**

Re-read by the orchestrator at `2558a25f` (column "re-read").

| id | severity | finding | re-read |
|---|---|---|---|
| M1 | major | `PersonFieldCheckTest` is the only test with a `gdr-person` schema and runs a submit save only. `TransitionStep` is built for every attempt, so `complete`, `reopen`, a resumed finalize and a numbered entry's first save share the code (`TransitionContext.java:380`), but none is tested. Routed: PLAN-15 deliverable 6. | yes (code and grep) |
| M2 | major | GDR-FORMS-13 fixes the format name `gdr-person`, the field's pointer and "every save and every finalizing transition", beyond the owner's Q3 of 2026-12-08; `design.adoc:1671` counts a list value as held as often as the tip holds it and cites "owner's decision of 2026-12-13", which the spec and the ledger do not hold. Owner confirmation. | yes (lines), no (decision) |
| M3 | major | `Definition` changed from a record to a final class and `DocumentTransitions` gained a `PersonDirectory` parameter before the verifier (`DocumentTransitions.java:189`, `:385`; base `:174`, `:358`); a new public `GitFormsLogMessages.WARN`. Covered by "breaking changes allowed until 1.0". | yes |
| m1 | minor | The bound 11 is flat: every in-place chain of 12 to 128 schemas that parsed before is refused whatever the data depth. Measured once (22 on Temurin 25.0.3, halved; `InPlaceCycles.java:61-73`); CI is green on Java 21, 25 and 27 at the merge head (the leaf could not read CI). Other shapes with more frames per data level are not measured. | yes |
| m2 | minor | `StageOperationsTest.completionWrittenInOrder` cannot fail: `YamlDocumentCodec.ordered` already sorts the keys (`:195-214`). Routed with M1. | no |
| m3 | minor | `WorkflowStagesTest.longChainAfterCycleLastInFile` bounds a wall clock at 3 s (`:229`, `assertTimeoutPreemptively`); 0.6 s measured: it can flake on a loaded runner. | yes (line) |
| m4 | minor | No test drives a `[` pattern through `DocumentTransitions.perform` (parse level only), and none drives the fetch-move listener throw named in the restore text. | no |
| m5 | minor | `DeadlinesTest.historyWalkCost` dropped with the doc claim: the paged-read count is no longer asserted. | no |
| l1 | lead | A resumed finalize never asks the directory (every value counts as held), so it never gives `UNAVAILABLE`; a tip written by a raw `StoreWriter.save` would finalize an unchecked person. | yes (leaf) |
| l2 | lead | On a numbered entry's first save every person value counts as new; a departed pseudonym in the draft blocks the draft-to-entry transition (documented). | yes (leaf) |

Refuted by the leaf: the landing's "`TestPersons.java` may conflict with another running plan". It is package-private
test code of `git-forms`; nothing in `git-directory` or `git-store` uses it and no test-jar is built. The
`ConcurrentWritersTest` failure is in `git-store`, which this diff does not touch.

Removed or reduced tests: the leaf found `validateDepthTimesChainOverflows` (obsolete with the bound: overflow at 127, a
`Valid` probe, `probe.chain() < 127`) replaced by the refusal test, which fails without the fix; `DataNodeTest` lost a
`System.out.printf` only; `DeadlinesTest.historyWalkCost` (m5); `TestPersons.entry` now answers `NOT_FOUND`.

| rule | verdict |
|---|---|
| no broad catch or throw | conforms (grep of the diff) |
| no dependency beyond EasyMock at test scope; `.github/` untouched | conforms (8 pom lines are the test dependency) |
| no test verifies a document | conforms |
| requirements change only on the owner's word | not shown (M2) |
| `AGENTS.md`: only the module's paragraph | conforms (one added line is over 120 characters) |
| `verify -Ppre-commit` explicit, rewrites inside the footprint | conforms (rewrite commits `628f244b`, `bfdaba1c`, `077bc3ab`, `1a8a675a` all in `git-forms`) |
| the person check reads `PersonDirectory` only; no pseudonym in a message or log | conforms |

## Routing (profile `consolidating`)

- M1 and m2 become deliverable 6 of PLAN-15 (it builds the transition and stage-operation paths; PLAN-16 is full at six).
- M2 goes to PLAN-15 as an inbound owner question, and is kept as a Watch.
- M3 follows the standing rule (breaking changes until 1.0); m1, m3 to m5 and the leads stay here.

## Metrics and anomalies

- Tokens `131,329,413`; wall clock `68,020` s (18 h 54 min, waits for the operator included); `effort=xhigh`
  (self-reported); `plugin_version` 0.1.2254 (finalize ran with skills from 0.1.2268).
- Operator waiver of simplify and functional review on a text-only commit; the code review was closed by the operator
  with one accepted finding. CodeRabbit reviewed commit `bfdaba1c` only; Sourcery refused the diff as too large.
- `review-gate` re-read 2026-12-14: 0 open threads, 0 findings, `merge_allowed: true`; the landing reports `unknown`.
  Sonar 0 at `0830fdf8` (the hotspot re-read was undecidable); CI green on Java 21, 25 and 27.
- The `quality-gate` command ran plain `verify` here too (candidates 041 to 045); the plan ran `-Ppre-commit`
  explicitly (four rewrite commits). The explicit run was not told by its spec (it predates the rule).

## Reconciliation actions

- [x] row `status` → `shipped`; `pr`, `landing` stamped
- [x] PLAN-15 spec: deliverable 6 and an inbound note
- [x] candidate lessons: 23 consolidated into `2026-12-14-09-001` (documentation: 004, 006, 010, 012 to 017, 024, 028 to
  030, 033, 034), `-002` (held, finalized and own-result decisions: 023, 025 to 027, 038) and `-003` (redaction and
  guard tests: 031, 036, 037); 22 concern `plan-marshall` (001 to 003, 005, 007 to 009, 011, 018 to 022, 032, 035, 039
  to 045), discarded here, now owed to it
- [x] epic.md, resume anchor, `queue-view.md`

## Follow-Ups

- **Operator:** M2 (`gdr-person`, list semantics, the "2026-12-13" decision); the plan-marshall candidates now owed
  (87 with PLAN-04's 22).
