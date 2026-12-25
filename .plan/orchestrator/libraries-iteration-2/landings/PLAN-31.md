# Landing analysis: PLAN-31, held branches and applied drafts

- Pull request: #229, merged through the merge queue as `dd55ab74` on 2026-12-25 08:13 UTC (head `c7526c42`, 54 files,
  +3316 / −1121, one PR).
- Run: `/land-spec`, Opus 5.6, effort high. Landing message `rb-31-held-branches-and-applied-drafts-001` (landing-check: complete except
  `total_tokens`).
- Re-read after the merge: `merge_allowed: true`, 0 unresolved threads; `build (25)`, `build (27)`, `sonar-build` and `conclusion` pass, so
  Java 27 is tested. The gate counts 0 review-body findings against the run's 3 (known parser gap). Sonar's open count is
  **not re-verified**; the run reports 0.
- **The spec's constraint "wait for the reviews of the final head" was not met**, as the run says itself: CodeRabbit reviewed
  `ea43d28d`, and nobody the last commit `c7526c42` but the reading below. The runbook now says that a stricter spec wins (#231).
- Plan profile: `consolidating`.

## Fidelity

`S/` = `git-store/src/main/java/.../store/`, `C/` = `git-core/src/main/java/.../core/`; at `dd55ab74`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | Bounded cost of a held branch | yes | `S/HoldStates.java:100-349`; `BranchHoldCostTest`, `HoldStatesTest` |
| 2 | Merge rules once, the check writes nothing | yes, m4 | `C/InCoreMerger.java:395-602`, `C/RepositoryReader.java` `update`, `delete`; `InCoreMergerTest.MergedFiles` |
| 3 | An ignored listed path is refused | yes | `C/worktrees/ListedPaths.java:156-184`; `CommitListedPathsRefusalTest` |
| 4 | No deletion applied twice | yes in `git-store`; M1 in `git-forms` | `S/AppliedDrafts.java`, `S/SaveAttempt.java`; `AppliedDraftTest` |
| 5 | `PER_KEY` statements | yes, m3 | Javadoc, design, diagram, concept, ADR 0012 |

## Three-layer analysis

One read-only leaf (level 3). By reading: no build, no test run. The orchestrator re-read M1, m2 and m3 at their lines; the rest is
the leaf's reading. Layer 1: sound but for m4. Layer 2: every file is explained. Layer 3: no blocker, one major.

- **M1 major, a published stage completion can be reverted:** a stage operation writes its draft commit C, an autosave A lands before the
  save reads the draft (`ExplicitSave.saveDraft`), and the push is published but answered as unreachable. The record then names A.
  `DraftStaging.restore` (`DraftStaging.java:225-260`) asks `AppliedDrafts.isUnsettled` for C only, gets `false`, and puts the staged
  values back on top of A. The next save counts from A and takes the completion back from the branch. Two rare events have to meet; the
  run fixed and tested only the autosave that lands after that read. Its cause is the same check in two minors: **m1** an autosave
  between `writtenAgain` and the restoring write is taken as applied and never published; **m2** when `takeBack` fails after the restore was
  written, the result is `FAILED` ("nothing was put back") and the next save publishes the restore.
- **m3 minor, false documents:** GDR-STORE-3 (`doc/requirements/git-store.adoc:50-53`) says that a rewrite counts only "before the clone
  fetched it", but a fetch records nothing (the design is right); `doc/concepts/storage-engine.adoc:84-85` still starts every missing
  branch at `main`.
- **m4 minor, the hold accepts one case more:** where the merge base holds a directory at a path, ours a file, and theirs changed the
  directory, an absent path restores the merge as well as the file does. The spec asked for one rule and for an unchanged hold, which exclude
  each other here. No content of a restricted key gets through.
- Infos: after an unseen first save of a numbered entry a later save under its ULID allocates a second number; `HoldStates` keeps one entry
  per judged commit until the signers change (documented); the public `InCoreMerger.attempt` over a repository became `mergedFiles`.

## Conformance

No broad catch or throw, reads through `RepositoryReader`, no dependency, no `.github` change, no test reads a document.

## Run report leads

Confirmed: the mechanisms of all five deliverables, the fixes after the review, the correction on `ObjectInserter.Formatter`. Refuted:
"a restore could take back a published completion: fixed" (M1) and "requirement made precise" (m3). Not checked: test counts, coverage, "seen
failing first".

## Routing (consolidating)

- PLAN-34 deliverable 6: M1, m1, m2, m3.
- Stay here: m4 and the infos.
- Closed by this landing: the two majors of PLAN-23's landing, PLAN-25 L3-1, landings/PLAN-29.md m3, landings/PLAN-10.md m1 to m5.

## Metrics

Tokens unknown. 54 files, +3316 / −1121.
