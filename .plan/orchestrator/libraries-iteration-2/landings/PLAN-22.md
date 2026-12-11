# PLAN-22 landing: domain terms, a draft is finalized into a version

epic: libraries-iteration-2
workstream: WS-07
PRs: cuioss/git-document-repository #144 (`032102b`), #145 (`29a59d4`), #146 (`f1f090e`), merged through the queue;
base `fbceea4`. #143, the one PR of the whole change, was closed unmerged.
message: `plan-22-domain-terms-012.md` (`landing-check`: `complete: false`)

## Deliverable fidelity vs spec

| Spec deliverable | Fidelity | Note |
|---|---|---|
| 1 `git-store` renames | shipped-as-specified | `Version`, `finalizeVersion`, `DocumentFinalization`; reference layout unchanged; log ids unchanged. |
| 2 `git-forms` and the other modules | shipped-modified | Mechanism `finalize`; "template tag" appears in no Java file (Done-when exempts the meaning). |
| 3 Documentation | shipped-modified | GDR-GEN-6's "publish" rule narrowed to the name for finalizing (owner, 2026-12-11, recorded in ADR-0011). |
| 4 `git-core` type renames | shipped-as-specified | All ten types; `anchor.releases` is now `anchor.versions`. |

Delivery in three PRs instead of one: CodeRabbit refused #143 as structurally too large and the operator chose to split.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, reason: depth of a merged read over about 220 files, separate
context). No build, no test. **Verdict: no blocker, no undisclosed behaviour change, no lost test; one major, which is
a recorded owner decision.**

Re-read by the orchestrator at `f1f090e` (marked "yes").

| id | layer | severity | finding | re-read |
|---|---|---|---|---|
| M1 | 3 | major | GDR-GEN-6 changed meaning (`general.adoc:336`): the ban on "publish" now covers only the name for finalizing. Owner's clarification of 2026-12-11, recorded in ADR-0011 and #146. No correction owed. | yes |
| m1 | 2 | minor | Lock and latch release renamed too, which the spec excludes: `CommitListenerTest.java:481, 927-947` ("the locks were finalized", a latch named `version`), `CommitSignatureTest.java:644`. | yes |
| m2 | 2 | minor | "Javadoc says template tag" not done (`DocumentTemplate.java:41`; also `git-forms/doc/design.adoc`, `usage.adoc`). | yes |
| m3 | 3 | minor | ADR-0011 `:130, :138` still speak of PLAN-22 as future; `:88` carries a "has landed" note. | yes |
| m4 | 3 | minor | `doc/README.adoc` glossary: a save "pushes one new commit"; a save without changes pushes none (CodeRabbit, #146). | no |
| i | 1-3 | info | Disclosed behaviour changes: `anchor.releases` is now ignored silently (an old `false` reverts to anchoring every version, no test pins it); only `Finalize ...` subjects are recovered. Exception and detail strings are missing from #145's table. GDR-GEN-6's `tag` rule omits annotated, YAML and DER tags, and its source line omits the 2026-12-11 clarification. | no |

No lost or weakened test: the leaf compared all 53 changed test files; the orchestrator's counts at `fbceea4` and
`f1f090e` are 2000 and 2001 test methods, 8448 and 8452 lines with an assertion. The 16 `weakened_test` flags the
operator accepted in the run were rename artefacts.

| rule | verdict |
|---|---|
| no broad catch or throw | conforms |
| no dependency; `.github/` untouched | conforms |
| no test verifies a document | conforms |
| renames only, no shim or alias | conforms |
| releasing a lock or reservation is not renamed | deviates (m1) |
| no requirement changes its meaning | deviates (M1, owner) |
| Java 21, 25, 27 and ArchUnit/enforcer | not shown by reading (CI green on the PRs) |

## Routing (profile `consolidating`)

- No deliverable added: M1 is the owner's own decision; the rest is minor and stays here.
- `anchor.releases`: Audit-Notary's `doc/specification/configuration.adoc:163` still lists the key (Watch).

## Metrics and anomalies

- Tokens `65,637,743`; wall clock `63,482` s (17 h 38 min). `plugin_version` 0.1.2254; `effort` unknown.
- The `ci-verify`, `functional-review`, `code-review` and `pre-push-quality-gate` records are bound to `874add8`, the
  head of the closed #143, not to what was merged.
- `verify -Ppre-commit` had no recorded run during the plan; the lane ran it afterwards on `f1f090e` (green, 3155
  tests, no file rewritten, as the landing message states). The resolved `quality-gate` command runs plain `verify`.
- `c91dee8`, the last commit of #146, has no CodeRabbit review (free review limit).
- `ConcurrentWritersTest.tenWritersWithOwnClones` failed once in fixture teardown (lesson `2026-11-22-21-001`).

## Routing and merge behavior

- `review-gate` re-read 2026-12-11: #143, #144, #145: 0 open threads, 0 findings. #146: 0 open threads, 1 review-body
  finding, 0 disposed, `merge_allowed: false` (m4). The landing's values were `unknown`; nothing is contradicted.
- Sonar: `0` as reported.
- `cleanup_owed=true`: the remote branch `feature/plan-22-domain-terms` (`874add8`) still exists.

## Reconciliation actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] PLAN-07, PLAN-11, PLAN-21 specs: naming note for the `git-core` renames
- [x] candidate lessons: 005 already covered by `2026-11-22-21-001`; 001 to 004 and 006 to 011 concern
  `plan-marshall`, discarded here (008 also names this project's `quality-gate` mapping, an Open Defect)
- [x] epic.md, resume anchor, `queue-view.md`

## Follow-Ups

- **Operator:** the leftover remote branch; the `quality-gate` mapping; sending the plan-marshall candidates.
