# Landing analysis: PLAN-56, a damaged reference or commit stops what it names and nothing else

epic: libraries-iteration-2
workstream: WS-08
pr: #297

- Pull request: #297, merged through the merge queue as `5fb18937` on 2026-12-30 02:14 UTC (head `3f1d496e`, 79 files, +3352 / −283, one PR).
- Run: `/land-spec`, runbook lane `rb-56-damaged-reference-stops-its-own`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-56-damaged-reference-stops-its-own-001` (complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard). `review-gate` reads 0 open threads and 4 body findings, none as handled, the known reading after a
  merge; the lane reports all four fixed. The lane's Sonar `0` and coverage 87.8 % are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | A checked lookup of one reference, no list for a commit id | shipped-as-specified | `CheckedReferences.exact`, `RepositoryReader.reference`, `GitIdentity.matchingRefs` |
| 2 | A damaged branch and an unparsable commit hold their own branch | shipped by the owner's answer "That branch alone"; two majors below | `BranchHold.fetchBranchByBranch`, `fetchFor`, `takenOut`; `BranchFaultTest` |
| 3 | A question about one name does not take a damaged file for a missing reference | shipped-as-specified; M1 brings the same effect back by another way | seven `exactRef` calls left, each with its reason |
| 4 | `packed-refs` and foreign files | shipped-as-specified | `requirePackedRefs`, `healthyPackedRefs`, `foreignFileIsNoFault` |
| 5 | Documents | shipped-as-specified; one wrong number (m1) | GDR-CORE-23, GDR-STORE-26, guides, duties, report |

Beyond the spec, each explained in the pull request: `RepositoryOperations.advertised`, `CloneInput.unfetched` with the mark `gdr.unfetched`, `RepositoryReader.deleteDamaged`, `StoreWriter.branchFaults()`.

## Three-Layer Analysis

Read by the orchestrator alone: the whole change of the main sources and of the documents, `BranchFaultTest`, the callers of the changed members in the modules above. No second reader, and nothing was run. Verdict:
**no blocker, two majors**.

### Layer 1 — Specified

- NEW-STORE-D-1 cannot be shown against a local remote, since JGit serves it in process; a test double shows it, checked against a real `git upload-pack`. Accepted.

### Layer 2 — Implemented

- Every "Done when" traces to a test with a control. No branch that was not checked is passed on as checked, and a held branch stays held beside a fault.

### Layer 3 — Correct

- **M1 (major): after an open that could not check `main`, the library answers "there is nothing" as a success.** The open takes the branch out of the clone (`BranchHold.takenOut`) and succeeds. `MainTip.read`
  takes a clone without `main` for an empty tip and answers `OK` (`MainTip.java:145-152`), so `GitPersonDirectory.load` and `Catalogs.load` publish an empty directory and empty catalogs; `StoreIndex` lists the branches
  without an error, so it is not stale and holds no finalized document; an inbox branch taken out reads as an inbox without messages (`OpenMessages.hasBranch`). Nothing but `branchFaults()` tells, and no module above
  `git-store` asks it. Reached by an unreadable commit in the history of `main`, by a damaged file of its fetched tip, and by a read that fails for a moment during the open; it lasts until a fetch can check the branch.
  Another writer of the clone loses the branch too. Before #297 the open failed. A write is safe: each attempt fetches and is refused with the fault.
- **M2 (major): calls of the modules above still end at the fault of another branch.** `fetchFor` serves the save, the finalize and the due check of `git-store`. `TransitionRunner` (`:178`, `:591`), `TransitionSave` (`:173`),
  `PersonSave` (`:495`), `Inbox` (`:404`, `:651`, `:696`) and `OpenMessages` (`:86`) call `writer.fetch()`, which is `FAILED` while any branch has a fault. So one damaged branch ends, for everybody, the call that resumes an unfinished
  finalize, the call for an entry the clone does not know yet, a person save that changes nothing, and every inbox operation of several steps. GDR-STORE-26 says that every other branch is read, saved and finalized. The pull
  request names the inbox alone as a known limit.

## Minors

- m1 `doc/quality-report/security-integrity.adoc`, the line of SEC-B-7: "#296 asks every such question with the checked lookup" is #297.
- m2 The Git tags and the notes are mirrors: a tag or a notes reference at an unparsable commit still ends every fetch, and a damaged file among them is written anew by the fetch. Documented.
- m3 While one branch fails, every save costs one listing of the remote and one fetch for each branch that moved. Documented.
- m4 `packed-refs` is read once more for each lookup.

## Metrics and Anomalies

- `total_tokens`: unknown. About 25 builds waited 15 to 45 minutes each; the runs with the fixes switched off alone cost about three hours. Gate 2 found two majors before the pull request, CodeRabbit one after it (a symbolic branch), all fixed.

## Routing and Merge Behavior

- One pull request through the merge queue. `cleanup_owed=false`; the worktree and the branch are gone. PLAN-59 has taken `main` in since.

## Reconciliation Actions

- Row PLAN-56: `shipped`, `pr` = `#297`, `landing` = `landings/PLAN-56.md`; message archived; row and spec archived.

## Follow-Ups

- M1 and M2 become deliverables of the next `git-store` plan.
- The lane asked the owner to confirm that an open deletes a branch it could not check from the clone. Confirmed on 2026-12-30, on the condition that every reader tells (epic.md, Decisions).
