<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug libraries-iteration-2`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug libraries-iteration-2`, and `git add` the result. -->

# Queue view: Libraries iteration 2: leftovers, readable documentation, contact attributes, messaging

## START HERE

**Resume anchor**: RESTART HERE (2026-12-13). PLAN-01, PLAN-02, PLAN-03, PLAN-05, PLAN-08, PLAN-18 and PLAN-22 SHIPPED and archived. RUNNING: PLAN-04 (forms leftovers, plan id forms-leftovers) and PLAN-06 (directory leftovers, plan id directory-leftovers), operator 2026-12-13. STAGED: PLAN-25 (git-core gaps of the client pm-mcp-core, WS-02, no open dependency; overlaps PLAN-21 on git-core): emit when a slot is free. Then PLAN-23 (overlaps PLAN-06 on PersonDirectory.java: ask the operator), PLAN-17 after 04 and 06, then PLAN-21, PLAN-07, PLAN-11, PLAN-14/15/16, PLAN-19, PLAN-20, PLAN-09, PLAN-10, PLAN-24 as Depends-on lines admit. NEXT ACTION: wait for the inbox landings, then 'analyze'; BEFORE landing, fetch origin and merge origin/chore/orchestrator-ledger into the ledger worktree (another session files into that remote branch; a push without it is rejected as non-fast-forward), rebase on origin/main, drain, land, emit. OPERATOR DECISIONS OWED: confirm ADR-0014 D17-D24; confirm PLAN-03's requirement lines; a plan for GDR-STORE-25, GDR-DIR-15 and the bound-entry tag write (PLAN-19 is full); sending 65 plan-marshall candidate lessons (PLAN-18 -004..-010; PLAN-22 -001..-004, -006..-011; PLAN-08 -001..-003, -024..-031, -033..-037; PLAN-03 -001..-004, -009..-022, -029..-041, -043); delete the remote branch of PLAN-22; the quality-gate command mapping (two plans now). OWNER QUESTIONS: four of landings/PLAN-01.md, one of landings/PLAN-02.md (L1-3, requirement text against the accepted failed-to-update-ref limit), M2 of landings/PLAN-18.md. STANDING RULES: `verify -Ppre-commit` is the gate (owner 2026-12-13); plan-marshall's quality-gate resolves plain verify (defect, see epic Open Defects), so check at every analysis that the plan ran `-Ppre-commit` explicitly; no-broad-catch (2026-12-07); no test verifies a document (2026-12-04); breaking changes allowed until 1.0; domain terms above git-core; strict mock(...) where a double must reject unexpected calls (lesson 2026-12-09-17-001); nothing emitted or landed without the operator's word; scripts run from /home/oliver/git/git-document-repository.
**Phase**: orchestrating
**Archived**: 9 rows in queue/archive/, 9 files in plans/archive/ and 1 charters in workstreams/archive/
**Running**:
- PLAN-04 (WS-02) — plan=forms-leftovers
- PLAN-06 (WS-02) — plan=directory-leftovers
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
| 1 | PLAN-04 | WS-02 | running | AGENTS.md; doc/requirements/general.adoc; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/pom.xml; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 2 | PLAN-06 | WS-02 | running | AGENTS.md; doc/adr/0006-Commits_name_pseudonyms_and_a_pluggable_person_directory_keeps_persons_in_Git_by_default.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; git-directory/doc/; git-directory/pom.xml; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java | plan-marshall |
| 3 | PLAN-07 | WS-03 | staged | AGENTS.md; doc/concepts/data-protection.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java | plan-marshall |
| 4 | PLAN-09 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging.adoc; pom.xml | plan-marshall |
| 5 | PLAN-10 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging-inbox.adoc; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/; pom.xml | plan-marshall |
| 6 | PLAN-11 | WS-05 | staged | AGENTS.md; doc/adr/; doc/concepts/data-protection.adoc; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 7 | PLAN-14 | WS-05 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 8 | PLAN-15 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 9 | PLAN-16 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; doc/resources/diagrams/; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 10 | PLAN-17 | WS-02 | staged | AGENTS.md; doc/requirements/git-store.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/CloneReader.java; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 11 | PLAN-19 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/README.adoc; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 12 | PLAN-20 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/src/main/java/de/cuioss/git/document/directory/Catalogs.java; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 13 | PLAN-21 | WS-02 | staged | AGENTS.md; doc/adr/; doc/requirements/git-core.adoc; doc/requirements/git-store.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/test/java/de/cuioss/git/document/core/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 14 | PLAN-23 | WS-06 | staged | AGENTS.md; doc/concepts/identity-and-signing.adoc; doc/requirements/git-store.adoc; git-store/README.adoc; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 15 | PLAN-24 | WS-06 | staged | AGENTS.md; doc/concepts/git-as-document-persistence.adoc; doc/concepts/schema-driven-documents.adoc; doc/requirements/git-forms.adoc; doc/requirements/git-store.adoc; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/README.adoc; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 16 | PLAN-25 | WS-02 | staged | AGENTS.md; doc/clients/pm-mcp-core.adoc; doc/requirements/git-core.adoc; git-core/README.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/main/resources/META-INF/native-image/; git-core/src/test/java/de/cuioss/git/document/core/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
