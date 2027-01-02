# Landing analysis: PLAN-65, a save and a finalize take only what they can keep

epic: libraries-iteration-2
workstream: WS-08
pr: #314

- Pull request: #314, merged through the merge queue as `38f7ffe5` on 2027-01-02 00:20 UTC (50 files, +1855 / −290, one PR).
- Run: `/land-spec`, runbook lane `rb-65-what-a-save-and-a-finalize-take`, Opus 5.6, effort not named, plugin 0.1.2369. Landing message `rb-65-what-a-save-and-a-finalize-take-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge (2027-01-02): the runs of the merge commit pass (Maven Build, Scorecard); `review-gate` reads 0 open threads and 1 body finding, not read as handled (known reading after a merge; the lane counts 1 handled). The lane's Sonar `0` and new coverage of 99.2 % are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A message cannot hide or imitate a trailer (STORE-A-2, STORE-D-2) | shipped-as-specified | `IdentityTrailers.checkMessage`; `SaveInputTest`, `IdentityTrailersTest` |
| 2 | An expected blob id is compared or refused (STORE-A-4) | shipped-as-specified | `SaveTrees.unexpected`; `SaveInputTest` |
| 3 | A file takes the place of a directory (STORE-A-3) | shipped with a major (M1) | `InCoreWriter.replacedDirectories`, `SaveTrees.blob`; `ReplacedDirectoryTest`, `InCoreWriterTest` |
| 4 | A finalize writes the names and paths of its document (NEW-CORE-B-1, SEC-B-2), by the owner's answer "No, refuse" | shipped-as-specified | `DocumentFinalization.walkChanges`; `FinalizedPathsTest` |
| 5 | A misspelled key stops the start (STORE-B-3); a commit id is documented as unchecked (STORE-B-2) | shipped-as-specified | `StoreConfiguration`; `StoreConfigurationTest` |
| 6 | Documents | shipped; three places are false (M1) | requirements, designs, guides, duties, eight `*Fixed:*` lines |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (level-3) on the merge commit, for this landing alone: eight findings in the write path of the store. The orchestrator re-read M1 end to end and m1 at `7dded25e`. Nothing was run.
- **Verdict:** layer 1 findings (one premise); layer 2 findings (M1, documents); layer 3 findings (M1). **No blocker, one major.**

### Layer 1 — Specified

- The spec asks for "a put above a file nobody deleted is refused as today". A put in a draft without any delete was never refused by the draft write; only the save after it failed. So keeping it "as today" does not meet the "Done when".

### Layer 2 and 3 — Implemented, Correct

- **M1 (major): a draft that puts a file at the path of a directory, without a delete, removes every file below it, and save and finalize publish that.** `InCoreWriter.replacedDirectories` (`:450-463`) guards only a put that has a delete below it, so the draft write drops the files. The diff of the draft then holds them as deleted, `SaveTrees.overlaps` counts them as changed by the draft, and the save carries deletes nobody asked for. Before #314 the draft was taken as well, but the save failed and nothing was published.
  `ReplacedDirectoryTest.inOneDraftAndFinalized` and `directoryEmptiedByAnother` hold this behaviour. `doc/requirements/git-store.adoc:75` asks for a conflict, `git-core/doc/design.adoc:466-468` says that the store refuses the case, and the `*Fixed:*` line of STORE-A-3 says that it stays refused. `git-store/doc/usage.adoc:342` asks for the deletes and does not say what happens without them.
  Not a blocker: the put has to name a directory of the caller's own document, and the history keeps the files. A file another user put below it meanwhile is still a conflict.

## Minors

- m1 `git-store/doc/design.adoc:2149` says that a reserved key is refused "also after or before spaces and tabs". A line that starts with a space is taken, rightly: Git reads it as a continuation.
- m2 On the route of `git-forms` without a draft, an expected id other than that of `document.yaml` has no effect: `saveFromStep` takes none (lane).
- m3 An expectation that names an existing path in another case or Unicode form has no effect (lane).

## Metrics and Anomalies

- `total_tokens`: unknown. No reviewer saw `ea527c23` as a whole; CodeRabbit checked its fixes in the threads.
- The run found by a mutation build that `signingFailureCarriesNoSecretAndNoThrowable` no longer reached the signing, and repaired it.

## Routing and Merge Behavior

- One pull request through the merge queue. CodeRabbit: 5 threads and 1 body finding, two declined. Sourcery: one finding, answered. `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-65: `shipped`, `pr` = `#314`, `landing` = `landings/PLAN-65.md`; message archived; row and spec archived.

## Follow-Ups

- M1 needs a plan; m1 goes with it.
