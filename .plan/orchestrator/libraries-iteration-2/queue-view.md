<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug libraries-iteration-2`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug libraries-iteration-2`, and `git add` the result. -->

# Queue view: Libraries iteration 2: leftovers, readable documentation, contact attributes, messaging

## START HERE

**Resume anchor**: RESTART HERE (2026-12-09). PLAN-01 SHIPPED (six PRs #124-#130, landings/PLAN-01.md, archived). Nothing running. NEXT ACTION: PLAN-02 (git-core) and PLAN-05 (git-timestamp) are admitted and emitted together (scope 2; only AGENTS.md shared); record each launched/running on the operator's word. Then drain the queued Audit Notary finding audit-notary-ui-extensibility-001 (on main via PR #126, in the ledger worktree after the land): five library requirements R1-R5 extending PLAN-18..20; disposition it BEFORE emitting PLAN-18. Owner questions from PLAN-01's landing (landings/PLAN-01.md Follow-Ups, five items) are open. AFTER: PLAN-22 domain terms ALONE (after PLAN-02, PLAN-05, PLAN-18); then PLAN-03, PLAN-08, PLAN-04 and PLAN-06, PLAN-17, PLAN-21, PLAN-07 and PLAN-11, PLAN-14/15/16, PLAN-19, PLAN-20, PLAN-09, PLAN-10 as the Depends-on lines admit. Land the ledger before each emit. STANDING RULES: no-broad-catch (2026-12-07); no test verifies a document (2026-12-04); breaking changes allowed until 1.0; domain terms above git-core (draft, save, finalize, version, checkpoint, tag); nothing emitted or landed without the operator's word; scripts run from /home/oliver/git/git-document-repository.
**Phase**: orchestrating
**Archived**: 3 rows in queue/archive/, 3 files in plans/archive/ and 1 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-02 (WS-02)
2. PLAN-05 (WS-02)
3. PLAN-03 (WS-02)
4. PLAN-08 (WS-04)
5. PLAN-04 (WS-02)
6. PLAN-06 (WS-02)
7. PLAN-07 (WS-03)
8. PLAN-09 (WS-04)
9. PLAN-10 (WS-04)
10. PLAN-11 (WS-05)
11. PLAN-14 (WS-05)
12. PLAN-15 (WS-06)
13. PLAN-16 (WS-06)
14. PLAN-17 (WS-02)
15. PLAN-18 (WS-07)
16. PLAN-19 (WS-07)
17. PLAN-20 (WS-07)
18. PLAN-21 (WS-02)
19. PLAN-22 (WS-07)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-02 | WS-02 | staged | AGENTS.md; doc/requirements/general.adoc; doc/requirements/git-core.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/test/java/de/cuioss/git/document/core/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/; git-testing/src/ | plan-marshall |
| 2 | PLAN-05 | WS-02 | staged | AGENTS.md; git-timestamp/doc/; git-timestamp/pom.xml; git-timestamp/src/main/java/de/cuioss/git/document/timestamp/; git-timestamp/src/test/java/de/cuioss/git/document/timestamp/ | plan-marshall |
| 3 | PLAN-03 | WS-02 | staged | AGENTS.md; doc/requirements/git-store.adoc; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/pom.xml; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 4 | PLAN-08 | WS-04 | staged | AGENTS.md; doc/README.adoc; doc/adr/; doc/concepts/messaging.adoc; doc/concepts/module-structure.adoc; doc/requirements/git-messaging-inbox.adoc; doc/requirements/git-messaging.adoc; doc/resources/diagrams/ | plan-marshall |
| 5 | PLAN-04 | WS-02 | staged | AGENTS.md; doc/requirements/general.adoc; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/pom.xml; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 6 | PLAN-06 | WS-02 | staged | AGENTS.md; doc/adr/0006-Commits_name_pseudonyms_and_a_pluggable_person_directory_keeps_persons_in_Git_by_default.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; git-directory/doc/; git-directory/pom.xml; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java | plan-marshall |
| 7 | PLAN-07 | WS-03 | staged | AGENTS.md; doc/concepts/data-protection.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java | plan-marshall |
| 8 | PLAN-09 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging.adoc; pom.xml | plan-marshall |
| 9 | PLAN-10 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging-inbox.adoc; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/; pom.xml | plan-marshall |
| 10 | PLAN-11 | WS-05 | staged | AGENTS.md; doc/adr/; doc/concepts/data-protection.adoc; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 11 | PLAN-14 | WS-05 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 12 | PLAN-15 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 13 | PLAN-16 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; doc/resources/diagrams/; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 14 | PLAN-17 | WS-02 | staged | AGENTS.md; doc/requirements/git-store.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/CloneReader.java; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 15 | PLAN-18 | WS-07 | staged | doc/README.adoc; doc/adr/; doc/concepts/data-protection.adoc; doc/concepts/directory-and-catalogs.adoc; doc/concepts/git-as-document-persistence.adoc; doc/concepts/schema-driven-documents.adoc; doc/requirements/git-directory.adoc; doc/requirements/git-forms.adoc; doc/requirements/git-store.adoc; doc/resources/diagrams/ | plan-marshall |
| 16 | PLAN-19 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 17 | PLAN-20 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/src/main/java/de/cuioss/git/document/directory/Catalogs.java; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 18 | PLAN-21 | WS-02 | staged | AGENTS.md; doc/adr/; doc/requirements/git-core.adoc; doc/requirements/git-store.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/test/java/de/cuioss/git/document/core/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 19 | PLAN-22 | WS-07 | staged | AGENTS.md; doc/README.adoc; doc/concepts/; doc/requirements/; doc/resources/diagrams/; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/main/java/de/cuioss/git/document/forms/FormsOutcome.java; git-forms/src/main/java/de/cuioss/git/document/forms/Mechanism.java; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java; git-store/src/main/java/de/cuioss/git/document/store/Release.java; git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java; git-store/src/main/java/de/cuioss/git/document/store/StoreReferences.java; git-store/src/test/java/de/cuioss/git/document/store/; git-timestamp/doc/; git-timestamp/src/main/java/de/cuioss/git/document/timestamp/ | plan-marshall |
