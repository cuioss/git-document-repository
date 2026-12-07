<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug libraries-initial-implementation`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug libraries-initial-implementation`, and `git add` the result. -->

# Queue view: Initial implementation of the libraries

## START HERE

**Resume anchor**: RESTART HERE (2026-12-07). PLAN-35-exception-handling (WS-07) is RUNNING as plan-35-exception-handling (the operator, 2026-12-07); /marshall-steward done (executor 0.1.2254).

DONE 2026-12-06/07: plan-marshall lessons forwarded (lessons-routing -193 to -198 landed by plan-marshall PR 2111, cc012eb; -199 written there, landed with the plan-marshall ledger land of this session if it succeeded - check `land status` in ~/git/plan-marshall). Architecture enrichment merged as PR #113 (cb00a8b). Inbox drained. Cleanup: 29 entries to history.md, owner-register.md. handle-open complete: HO-1 to HO-21 in epic.md Decisions § 2026-12-07 handle-open.

STANDING RULE (owner, 2026-12-07, HO-20): catching/throwing Throwable, Exception, RuntimeException is always a bug outside framework code; framework-code exemptions are the owner's word.

NEXT ACTION: wait for PLAN-35 (inbox message or landing: analyze), then close this epic: its follow-ups are already staged in the successor epic libraries-iteration-2 (PLAN-01 to PLAN-10; carry any PLAN-35 residue there). PLAN-35 was emitted as:
/plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-35-exception-handling.md"
PLAN-35 runs alone and first. After it lands, stage (on the operator's word) the documentation plan first (HO-18 AGENTS.md split per module, HO-14 NFR-4, HO-13/HO-15 docs, the PLAN-33/34 text findings, JGit 7.8.0 comment sweep), then one container plan per module carrying HO-5, HO-9, HO-10, HO-11, HO-12, HO-13, HO-15, HO-16 and HO-19's Done-when.

OPEN FOR THE OPERATOR: owner-register.md (0.1.0 release via /release, S4449 suppressions, GIT_STORE_REQUIRE_CROSS_CHECKS); PLAN-35 refine asks which sites are framework code.

STANDING RULES and OPERATIONS: unchanged (epic.md Decisions; scripts run from /home/oliver/git/git-document-repository and exit 0 on error; nothing launched, landed or emitted without the operator's word).
**Phase**: orchestrating
**Archived**: 34 rows in queue/archive/, 34 files in plans/archive/ and 6 charters in workstreams/archive/
**Running**:
- PLAN-35 (WS-07) — plan=plan-35-exception-handling
**Queue** (staged, in order):
- (empty)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-35 | WS-07 | running | AGENTS.md; doc/design.adoc; doc/extending.adoc; doc/requirements/general.adoc; doc/requirements/git-store.adoc; doc/usage.adoc; git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/; git-testing/src/main/java/de/cuioss/git/document/testing/LocalRepositoryExtension.java; git-timestamp/src/main/java/de/cuioss/git/document/timestamp/TimeStampTokens.java | plan-marshall |
