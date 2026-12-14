# PLAN-06 landing: `git-directory` leftovers and the read-only `PersonDirectory`

epic: libraries-iteration-2
workstream: WS-02
PR: cuioss/git-document-repository #156 (`1518243b`), merged through the merge queue; base `047ce48a` (63 files, +5178/-737, 35 commits)
message: `directory-leftovers-018.md` (17 candidate lessons before it; `landing-check`: `effort` and four review/Sonar counts `unknown`)

## Deliverable fidelity vs spec

| Spec deliverable | Fidelity | Note |
|---|---|---|
| 1 `PersonDirectory` read-only | shipped-as-specified | The five methods are gone from the interface; `GitPersonDirectory` keeps them as provider methods (`save`, `saveUnbound`, `bind`, `erase`, `unbound`) without `@Override`; the refusing overrides and `WRITE_REFUSED` are removed; ADR-0006 carries a dated correction. GDR-DIR-3 (the requirement) is unchanged; GDR-STORE-19 and GDR-STORE-24 were reworded instead. |
| 2 Catalog check | shipped-modified | `Catalogs.saveStep()` returns `CatalogCheck`; it refuses `MALFORMED` before the commit a deleted entry, an unknown parent, a cycle, a duplicate id and a left-out entry (`CatalogCheckTest`, six refusal tests that fail). It needed a public `git-store` change the spec did not declare: `SaveStep.Refusal(StoreOutcome)`. |
| 3 Carried findings | shipped-as-specified | Clone check in `attach` (`shouldRefuseForeignClone` in both classes), L3-1, L3-2, L3-4, L3-5/L2-7, L3-14, L2-5, each re-read at the base. |
| 4 EasyMock and log test | shipped-as-specified | `org.easymock:easymock`, test scope, version from the parent, approval comment 2026-12-07, the only pom change; `GitDirectoryLogMessagesTest` with a negative control (`BrokenHolder`). |
| 5 Class Javadoc on a failed save | shipped-as-specified | The base sentence is replaced (`GitPersonDirectory.java:98-104`, `PersonSave.java:77-85`): no draft before the draft write, otherwise the draft stays until `expireDrafts` or a later saved save of the same entry. |

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, reason: 63 files and 5,200 lines of a merged read, separate context). No build.
**Verdict: no blocker defect. Three things go beyond the spec and the owner's word: the public `SaveStep.Attempt` views, the same-tree no-commit rule (GDR-STORE-3), and a flake fix in `git-testing`.**

Re-read by the orchestrator at `1518243b` (column "re-read").

| id | severity | finding | re-read |
|---|---|---|---|
| M1 | major | `SaveStep.Attempt` gained four abstract methods, `tipBlobIds`, `blobIds`, `tipModes`, `modes` (`SaveStep.java:144-185`), public in the exported package. Every other `Attempt` implementor breaks (`git-forms` `CloneReader` had to implement them). The landing says the operator was told and did not answer, so it is **not approved**. They serve parse reuse by blob id and the link filter, not the spec. | yes |
| M2 | major | `GDR-STORE-3` gains a new must-statement: a save whose commit would hold the tip's tree writes no commit and reports saved with that tip (`doc/requirements/git-store.adoc:38`, `ExplicitSave.leavesTargetAsItIs`). The PR body says "approved by the owner"; neither the spec nor the ledger holds that decision. Consequence the PR names: the attestation of such a save is recorded nowhere and the commit id in `Saved` is not one the save wrote. Owner confirmation. | yes (text); no (decision) |
| M3 | major (spec) | Layer 1: the spec's Expected Surface lists one `git-store` file, `PersonDirectory.java`, but deliverable 2 ("refuse as `MALFORMED`") could not be met at the base: `SaveStep.Refusal()` carried no outcome and ended every save `REFUSED`. The public `Refusal(StoreOutcome)`, `StoreWriter.newDraft` and `StoreWriter.checkAttestation` (`StoreWriter.java:240`, `:255`, Javadoc'd, not named in the spec) are the consequence. Breaking, covered by "until 1.0". | yes |
| m1 | minor | Done-when 5 contradicts itself read literally (the Javadoc must not say a refused save keeps its draft; the code keeps it, `CatalogCheckTest` asserts `draftKept`). The intent is met. Spec-authoring defect. | yes |
| m2 | minor | The spec says "update GDR-DIR-3": the requirement is untouched, ADR-0006 and the design were updated, and `GDR-STORE-19`, `GDR-STORE-24`, `GDR-DIR-11` and the `general.adoc` outcome table were reworded as consequences of deliverables 1 and 2. The `general.adoc` rows ("a save whose per-attempt step refused with it" for `UNAVAILABLE`, `MALFORMED`) follow from `Refusal(StoreOutcome)`. | yes |
| m3 | minor | Scope expansion with no deliverable: `LocalRepositoryExtension.keepGarbageCollectionInForeground` (`receive.autogc=false`, `gc.autoDetach=false`) and its nested test `GarbageCollectionAfterPush`, which sets the JGit-internal `GC.setExecutor` (global state, `@Isolated`) and asserts exactly 52 packs: brittle across JGit versions. The test can fail. No new broad catch. | yes |
| m4 | minor | `CatalogCheckTest` has no save-level test for a team naming itself as parent (read level only, `CatalogsTest:326`), none for a cycle through a deleted parent, none that a save repairing an already-unreadable tip catalog is accepted. The code is right by reading (`CatalogSnapshot.java:716`, `:268-277`). | no |
| m5 | minor | `PersonYaml`: `holdsNoContent` skips a leading U+FEFF (`:716-721`) while `isBlockSequence` and `withoutEmptyFlowSequence` do not (`:642-670`, `:753`): a BOM-prefixed `erasures.yaml` of `# comment` or `[]` lets `create` go through and refuses `erase` as `ERASURES_NOT_A_SEQUENCE` until the file is fixed outside. Not tested. | yes (the skip and its single use; the effect by reading) |
| m6 | minor | `CatalogCheck.AttemptSource.blobId(path)` for a path with no `/` asks `blobIds("")` and `modes("")`: one full-tree walk (two) per attempt for a top-level catalog file such as `tags.yaml`. Performance only. | no |
| m7 | minor | Kept limits, reported in the PR body: the commit write path (`leavesTargetAsItIs`, `apply()`) calls `TreeWalk.forPath` on the tip without the `ArrayIndexOutOfBoundsException` conversion the step's view has (`ExplicitSave.java:687`); the save step lists a symbolic link where `MainTip` and the index skip links (`PersonSave.java:868`). Both only on corrupt or foreign-written repositories. | yes (code) |
| m8 | minor | The landing counts "9 of 9 deliverables"; the spec has five plus carried items, so the figure cannot be traced. | yes |
| l1 | lead | `GitPersonDirectory.pseudonym` still answers the pseudonym a first `login()` holds in memory to every thread (`:742-751`): a write by another thread is authored under a pseudonym with no entry, orphaned if the person later binds to another one. PLAN-03's owner question is **unchanged at head**; the bound-meanwhile lead is covered by `FirstLoginTest.shouldAnswerEntryBoundBetweenDraftAndSave`. | yes |
| l2 | lead | The `ArrayIndexOutOfBoundsException` translation is a workaround for a JGit parser defect; whether `SaveStepTest.brokenTreeOfTheTipFailsTheReadOfTheStep` triggers it on every JGit version of the matrix is not shown by reading (CI is green at the head). | not shown |

`catch (ArrayIndexOutOfBoundsException)` (five places) is a specific type, so it is within the owner's rule of 2026-12-07.

| rule | verdict |
|---|---|
| no broad catch or throw | conforms (the diff holds `throws Exception` on test methods only; see candidate 007) |
| no dependency beyond EasyMock at test scope; `.github/` untouched | conforms |
| no test verifies a document | conforms |
| requirements change only on the owner's word | not shown (M2) |
| `AGENTS.md`: only the module's paragraph | conforms (one hunk) |
| domain terms | conforms |
| license header, JSpecify, results | conforms |
| `verify -Ppre-commit` explicit, rewrites inside the footprint | the gate ran with the profile (candidate 007 shows its rewrites); the plan's spec did not tell it to (it predates the rule); the rewrite commits were not read |

## Routing (profile `consolidating`)

- No blocker, no false claim, no test that cannot fail: no deliverable is appended for a defect.
- M1, M2 go to the operator (Watch + question). m3 stays here.
- m5 (BOM) and m4 (catalog check gaps) are minors for the next plan that edits `git-directory` (PLAN-07); they stay in this record.
- m7 (commit-write path conversion) belongs with PLAN-17 deliverable 5; PLAN-17 gets an "Inbound from PLAN-06's landing" note (no new deliverable: it is at six).
- Candidate 007 (`SimplifyTestThrows` rewrites a specific test `throws` back to `throws Exception`) is an owner decision, recorded as an Open Defect.

## Metrics and anomalies

- Tokens `118,987,930`; wall clock `78,152` s (21 h 43 min, waits for the operator included); `effort=unknown`; the finalize phase spent 52 % of the plan's tokens (candidate 015).
- The operator waived the re-fire of `finalize-step-simplify`, `functional-review` and `code-review` at `4379c583`; the reviews last covered `4191bb86`, CodeRabbit `9950cac1`. CodeRabbit found eight real defects after the internal rounds (candidates 001 to 006).
- `review-gate` re-read 2026-12-14: 0 open threads, 0 findings, `merge_allowed: true`; the landing reports `unknown`. CI green on Java 21, 25 and 27, `build / conclusion` pass at the merge head. Sonar 0 at `4379c583` per the landing; hotspots undecidable, so `unknown`.
- The squash message holds the whole PR description (candidate 014).

## Reconciliation actions

- [x] row `status` → `shipped`; `pr`, `landing` stamped
- [x] PLAN-17 spec: inbound note
- [x] candidate lessons: 6 consolidated into `2026-12-14-13-001` (001, 002, 006) and `-002` (003 to 005); 007 is an owner decision (Open Defect); 10 concern `plan-marshall` (008 to 017), discarded here, now owed to it (97 with the earlier ones)
- [x] epic.md, resume anchor, `queue-view.md`

## Follow-Ups

- **Operator:** M1 (`SaveStep.Attempt` views), M2 (GDR-STORE-3 and the same-tree rule), the `SimplifyTestThrows` decision, `pseudonym()` (PLAN-03's question, unchanged).
- The 97 plan-marshall candidates owed.
