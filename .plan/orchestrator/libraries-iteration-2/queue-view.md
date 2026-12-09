<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug libraries-iteration-2`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug libraries-iteration-2`, and `git add` the result. -->

# Queue view: Libraries iteration 2: leftovers, readable documentation, contact attributes, messaging

## START HERE

**Resume anchor**: RESTART HERE (2026-12-09). PLAN-01 and PLAN-05 SHIPPED and archived. RUNNING: PLAN-02 (git-core leftovers). EMITTED, awaiting the operator's launch: PLAN-18 (labels concept; carries D14 and D15 from Audit Notary); record 'launched' then 'running' only on the operator's word. NEXT ACTION: when PLAN-02 reports its inbox landing, 'analyze' (inbox drain, three-layer leaf), then land and emit. AFTER: PLAN-22 ALONE after PLAN-02 and PLAN-18; then PLAN-03, PLAN-08, PLAN-04 and PLAN-06, PLAN-17, PLAN-21, PLAN-07 and PLAN-11, PLAN-14/15/16, PLAN-19, PLAN-20, PLAN-23 (after PLAN-03, PLAN-22), PLAN-09, PLAN-10, PLAN-24 (after PLAN-20, PLAN-23) as Depends-on lines admit. OWED: reply to Audit Notary written but not delivered (push 403; Watch in epic.md); four owner questions of landings/PLAN-01.md; operator choice whether to route the three plan-marshall candidate lessons of PLAN-05 (-003, -004, -006) to the plugin repository; PLAN-05 minors M-1..M-7 are in landings/PLAN-05.md only. STANDING RULES: no-broad-catch (2026-12-07); no test verifies a document (2026-12-04); breaking changes allowed until 1.0; domain terms above git-core; strict mock(...) where a double must reject unexpected calls (lesson 2026-12-09-17-001); nothing emitted or landed without the operator's word; scripts run from /home/oliver/git/git-document-repository.
**Phase**: orchestrating
**Archived**: 4 rows in queue/archive/, 4 files in plans/archive/ and 1 charters in workstreams/archive/
**Running**:
- PLAN-02 (WS-02)
**Queue** (staged, in order):
1. PLAN-03 (WS-02)
2. PLAN-08 (WS-04)
3. PLAN-04 (WS-02)
4. PLAN-06 (WS-02)
5. PLAN-07 (WS-03)
6. PLAN-09 (WS-04)
7. PLAN-10 (WS-04)
8. PLAN-11 (WS-05)
9. PLAN-14 (WS-05)
10. PLAN-15 (WS-06)
11. PLAN-16 (WS-06)
12. PLAN-17 (WS-02)
13. PLAN-18 (WS-07)
14. PLAN-19 (WS-07)
15. PLAN-20 (WS-07)
16. PLAN-21 (WS-02)
17. PLAN-22 (WS-07)
18. PLAN-23 (WS-06)
19. PLAN-24 (WS-06)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-02 | WS-02 | running | AGENTS.md; doc/requirements/general.adoc; doc/requirements/git-core.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/test/java/de/cuioss/git/document/core/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/; git-testing/src/ | plan-marshall |
| 2 | PLAN-03 | WS-02 | staged | AGENTS.md; doc/requirements/git-store.adoc; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/pom.xml; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 3 | PLAN-08 | WS-04 | staged | AGENTS.md; doc/README.adoc; doc/adr/; doc/concepts/messaging.adoc; doc/concepts/module-structure.adoc; doc/requirements/git-messaging-inbox.adoc; doc/requirements/git-messaging.adoc; doc/resources/diagrams/ | plan-marshall |
| 4 | PLAN-04 | WS-02 | staged | AGENTS.md; doc/requirements/general.adoc; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/pom.xml; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 5 | PLAN-06 | WS-02 | staged | AGENTS.md; doc/adr/0006-Commits_name_pseudonyms_and_a_pluggable_person_directory_keeps_persons_in_Git_by_default.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; git-directory/doc/; git-directory/pom.xml; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java | plan-marshall |
| 6 | PLAN-07 | WS-03 | staged | AGENTS.md; doc/concepts/data-protection.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java | plan-marshall |
| 7 | PLAN-09 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging.adoc; pom.xml | plan-marshall |
| 8 | PLAN-10 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging-inbox.adoc; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/; pom.xml | plan-marshall |
| 9 | PLAN-11 | WS-05 | staged | AGENTS.md; doc/adr/; doc/concepts/data-protection.adoc; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 10 | PLAN-14 | WS-05 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 11 | PLAN-15 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 12 | PLAN-16 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; doc/resources/diagrams/; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 13 | PLAN-17 | WS-02 | staged | AGENTS.md; doc/requirements/git-store.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/CloneReader.java; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 14 | PLAN-18 | WS-07 | staged | doc/README.adoc; doc/adr/; doc/concepts/data-protection.adoc; doc/concepts/directory-and-catalogs.adoc; doc/concepts/git-as-document-persistence.adoc; doc/concepts/schema-driven-documents.adoc; doc/requirements/git-directory.adoc; doc/requirements/git-forms.adoc; doc/requirements/git-store.adoc; doc/resources/diagrams/ | plan-marshall |
| 15 | PLAN-19 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 16 | PLAN-20 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/src/main/java/de/cuioss/git/document/directory/Catalogs.java; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 17 | PLAN-21 | WS-02 | staged | AGENTS.md; doc/adr/; doc/requirements/git-core.adoc; doc/requirements/git-store.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/test/java/de/cuioss/git/document/core/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 18 | PLAN-22 | WS-07 | staged | AGENTS.md; doc/README.adoc; doc/concepts/; doc/requirements/; doc/resources/diagrams/; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/main/java/de/cuioss/git/document/forms/FormsOutcome.java; git-forms/src/main/java/de/cuioss/git/document/forms/Mechanism.java; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java; git-store/src/main/java/de/cuioss/git/document/store/Release.java; git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java; git-store/src/main/java/de/cuioss/git/document/store/StoreReferences.java; git-store/src/test/java/de/cuioss/git/document/store/; git-timestamp/doc/; git-timestamp/src/main/java/de/cuioss/git/document/timestamp/ | plan-marshall |
| 19 | PLAN-23 | WS-06 | staged | AGENTS.md; doc/concepts/identity-and-signing.adoc; doc/requirements/git-store.adoc; git-store/README.adoc; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 20 | PLAN-24 | WS-06 | staged | AGENTS.md; doc/concepts/git-as-document-persistence.adoc; doc/concepts/schema-driven-documents.adoc; doc/requirements/git-forms.adoc; doc/requirements/git-store.adoc; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/README.adoc; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
