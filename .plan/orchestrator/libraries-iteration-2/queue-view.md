<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug libraries-iteration-2`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug libraries-iteration-2`, and `git add` the result. -->

# Queue view: Libraries iteration 2: leftovers, readable documentation, contact attributes, messaging

## START HERE

**Resume anchor**: RESTART HERE (2026-12-14). PLAN-01, 02, 03, 04, 05, 06, 08, 18, 22 SHIPPED and archived. NOTHING RUNNING OR LAUNCHED. ADMITTED and not emitted: PLAN-17 (callback failure policy, the critical path: PLAN-21, 11, 07 and everything behind them wait for it), PLAN-23 (signers scoped by path) and PLAN-25 (git-core client gaps). Their declared surfaces overlap pairwise (PLAN-17/23 4, PLAN-17/25 4, PLAN-23/25 2: git-store source, git-store requirement and design files, AGENTS.md), so the operator picks the pair (recommended: PLAN-17 with PLAN-25, whose git-store work is only caller adaptations; or PLAN-17 alone, its spec says never in parallel with another git-store plan). Emit command: /plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-NN-slug.md". Blocked until PLAN-17: PLAN-21, then PLAN-07, PLAN-11, PLAN-14/15/16 (PLAN-15 carries deliverable 6 and an owner question), PLAN-19, PLAN-20, PLAN-09, PLAN-10, PLAN-24. NEXT ACTION: operator names the pair; then emit, confirm 'running' on the operator's word, wait for the inbox landing, 'analyze'. BEFORE landing, fetch origin and merge origin/main into the ledger worktree with -X ours (a rebase replays old squashed commits and conflicts). OPERATOR DECISIONS OWED: owner decision on the SimplifyTestThrows recipe vs the no-broad-catch rule (Open Defects); confirm PLAN-06's three beyond-the-spec items (SaveStep.Attempt views, GDR-STORE-3 same-tree line, git-testing GC fix); PLAN-03's pseudonym() question (unchanged at 1518243b); confirm ADR-0014 D17-D24; PLAN-03's requirement lines; GDR-FORMS-13; a plan for GDR-STORE-25, GDR-DIR-15 and the bound-entry tag write; sending 97 plan-marshall candidate lessons (PLAN-18 -004..-010; PLAN-22 -001..-004, -006..-011; PLAN-08 -001..-003, -024..-031, -033..-037; PLAN-03 -001..-004, -009..-022, -029..-041, -043; PLAN-04 -001..-003, -005, -007..-009, -011, -018..-022, -032, -035, -039..-045; PLAN-06 -008..-017). OWNER QUESTIONS: four of landings/PLAN-01.md, one of landings/PLAN-02.md (L1-3), M2 of landings/PLAN-18.md. STANDING RULES: `verify -Ppre-commit` is the gate (owner 2026-12-13); plan-marshall's quality-gate resolves plain verify (defect), so every spec carries the explicit-run rule and each analysis checks it; no-broad-catch (2026-12-07); no test verifies a document (2026-12-04); breaking changes allowed until 1.0; domain terms above git-core; nothing emitted or landed without the operator's word; scripts run from /home/oliver/git/git-document-repository.
**Phase**: orchestrating
**Archived**: 11 rows in queue/archive/, 11 files in plans/archive/ and 1 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-07 (WS-03)
2. PLAN-09 (WS-04)
3. PLAN-10 (WS-04)
4. PLAN-11 (WS-05)
5. PLAN-14 (WS-05)
6. PLAN-15 (WS-06)
7. PLAN-16 (WS-06)
8. PLAN-17 (WS-02)
9. PLAN-19 (WS-07)
10. PLAN-20 (WS-07)
11. PLAN-21 (WS-02)
12. PLAN-23 (WS-06)
13. PLAN-24 (WS-06)
14. PLAN-25 (WS-02)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-07 | WS-03 | staged | AGENTS.md; doc/concepts/data-protection.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java | plan-marshall |
| 2 | PLAN-09 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging.adoc; pom.xml | plan-marshall |
| 3 | PLAN-10 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging-inbox.adoc; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/; pom.xml | plan-marshall |
| 4 | PLAN-11 | WS-05 | staged | AGENTS.md; doc/adr/; doc/concepts/data-protection.adoc; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 5 | PLAN-14 | WS-05 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 6 | PLAN-15 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 7 | PLAN-16 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; doc/resources/diagrams/; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 8 | PLAN-17 | WS-02 | staged | AGENTS.md; doc/requirements/git-store.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/CloneReader.java; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 9 | PLAN-19 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/README.adoc; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 10 | PLAN-20 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/src/main/java/de/cuioss/git/document/directory/Catalogs.java; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 11 | PLAN-21 | WS-02 | staged | AGENTS.md; doc/adr/; doc/requirements/git-core.adoc; doc/requirements/git-store.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/test/java/de/cuioss/git/document/core/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 12 | PLAN-23 | WS-06 | staged | AGENTS.md; doc/concepts/identity-and-signing.adoc; doc/requirements/git-store.adoc; git-store/README.adoc; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 13 | PLAN-24 | WS-06 | staged | AGENTS.md; doc/concepts/git-as-document-persistence.adoc; doc/concepts/schema-driven-documents.adoc; doc/requirements/git-forms.adoc; doc/requirements/git-store.adoc; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/README.adoc; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 14 | PLAN-25 | WS-02 | staged | AGENTS.md; doc/clients/pm-mcp-core.adoc; doc/requirements/git-core.adoc; git-core/README.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/main/resources/META-INF/native-image/; git-core/src/test/java/de/cuioss/git/document/core/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
