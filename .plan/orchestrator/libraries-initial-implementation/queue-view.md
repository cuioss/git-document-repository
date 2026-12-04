<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug libraries-initial-implementation`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug libraries-initial-implementation`, and `git add` the result. -->

# Queue view: Initial implementation of the libraries

## START HERE

**Resume anchor**: RESTART HERE (2026-12-04, restart prepared). Nothing running, inbox empty. main is 4fc605b before this ledger land: PR #104 (PLAN-30, docs restructure), #105 (all document tests removed), #106 (DomainTermAbsenceTest as ArchUnit rules), #107 (slf4j-api 2.0.19 managed in the root pom; consumers still resolve JGit's 2.0.18, untested).

NEXT ACTION: nothing is due until the operator speaks. Queue: PLAN-33 (docs currency: concepts, ADRs and the left-over text above the modules; 4 deliverables) and PLAN-34 (module docs: README, usage and extension guides of all six modules; 6 deliverables), both WS-06, staged, re-grounded at 4fc605b, emit_allowed, blocking verdicts 0, runnable together (shared file doc/README.adoc only). Commands: /plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-33-docs-currency.md" and the same with PLAN-34-module-docs.md. auto_emit=false: record running only on the operator's word.

STANDING RULES (epic.md Decisions): (1) OWNER: NO TEST VERIFIES A DOCUMENT; never stage, fold or ask for one; compare the configured skills before any checking tool and put the overlap to the owner; reviews still finding new cases after two rounds go to the owner as ship, cut or redesign. (2) A landing finding goes into the staged plan that fits by content, a layer-3 defect only on the operator's word; a launched or running plan is frozen. (3) Every plan-marshall lesson goes to the lessons-routing inbox of /home/oliver/git/plan-marshall (inbox write or amend, run from that repository; next number 180); module lessons go to the local store (manage-lessons add, set-body). (4) A spec adding a dependency, test scope too, names both places that list it: GDR-GEN-1 of the module design and the table under GDR-GEN-1 in doc/requirements/general.adoc.

WHEN A PLAN LANDS: analyze (inbox drain; one read-only level-3 leaf per landing, a second to cluster many lessons; re-read every checked point; read the PR body before calling anything a deviation, it records the owner's answers), then the proactive emit; land only on the operator's word.

OPEN FOR THE OPERATOR (full text in epic.md Open Defects): (a) PLAN-30 follow-ups: GDR-GEN-3 twice (INVALID person field has no check; GitIdentity throws IOException), GDR-STORE-19 author rule not enforced, GDR-GEN-5 EasyMock in four modules, GDR-STORE-21 met in part, no test of a tag above 16 MiB, three code-only assertions lost with the catalogue tests. (b) Layer-3 minors with no staged plan: PLAN-16 (9), PLAN-27 (4), PLAN-24, 25, 26, 28, 29; the git-store accessor for a StoreWriter's clone; container plans per module would take them. (c) GDR-DIR-3 was rewritten by PLAN-16: accept or change PersonDirectory in git-store. (d) L3-10: StackOverflowError escapes save. (e) Currency items still open: release version 999999999, native image unverified, catalog write path (PLAN-33 asks), the stage rule's IllegalArgumentException, JGit 7.8.0 comments in git-forms. (f) Sonar suppressions without operator selection (IdentityTrailers 162, LinkTargets S4968, TransitionStep S107, DataNode S1643, S2143, StoreConfiguration S4449); the Auth-Method mfa fixtures. (g) The 0.1.0 release (operator act, /release). (h) handle-open pass for the old defects of PLAN-08 to PLAN-11, PLAN-17, PLAN-20. (i) The plan-marshall registry pin is behind the executor, the only restart-check signal that stays not_ready. (j) GIT_STORE_REQUIRE_CROSS_CHECKS in the reusable workflow (owner's .github). (k) Consumer notes for Audit-Notary: moved documentation addresses (PR #104), NotPerformed.allocatedKey, changed public constructors of PLAN-27. (l) Housekeeping: worktree .plan/temp/verify-archunit left by the ArchUnit task, merged local branch chore/slf4j-api-version, epic.md needs condense, empty skills_by_profile and stale .plan/project-architecture, ConcurrentWritersTest cleanup flake, lesson 2026-12-04-10-005 is voided in place (superseded by 2026-12-04-13-001), the -Ppre-commit drift Watch looks gone.

OPERATIONS: scripts run from /home/oliver/git/git-document-repository and exit 0 on error, so read status. Nothing is launched, landed or emitted without the operator's word. Ledger JSON, logs, resume_anchor.md and queue-view.md change only through scripts; epic.md, settled.md, plans and lessons-moved.md only through Edit or Write. PR bodies end with the Claude Code line and the session URL, the land PR body carries none. main uses the merge queue; a land whose queue entry stalls without a merge-group run was fixed once by enqueuing again (PR #103). History before this anchor: epic.md, settled.md, landings/ and lessons-moved.md.
**Phase**: orchestrating
**Archived**: 32 rows in queue/archive/, 32 files in plans/archive/ and 5 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-33 (WS-06)
2. PLAN-34 (WS-06)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-33 | WS-06 | staged | doc/README.adoc; doc/adr/; doc/clients/pm-mcp-core.adoc; doc/concepts/; doc/requirements/; pom.xml | plan-marshall |
| 2 | PLAN-34 | WS-06 | staged | AGENTS.md; README.adoc; doc/README.adoc; git-core/; git-directory/; git-forms/; git-store/; git-testing/; git-timestamp/ | plan-marshall |
