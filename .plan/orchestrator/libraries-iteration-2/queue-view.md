<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug libraries-iteration-2`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug libraries-iteration-2`, and `git add` the result. -->

# Queue view: Libraries iteration 2: leftovers, readable documentation, contact attributes, messaging

## START HERE

**Resume anchor**: RESTART HERE (2026-12-08, after cleanup and condense). 20 staged plans in WS-01 to WS-07, none launched; the corpus is clean (35 claims re-grounded at a6d44c3, 0 blocking; surfaces 20/20 declarative; Done-when lint 0; every spec emit_allowed). Narrative: epic.md is the condensed forward view, history.md (generation 1) the verbatim record; owner-register.md holds the operator's open facts (S4449 suppressions, GIT_STORE_REQUIRE_CROSS_CHECKS, the 0.1.0 release).

NEXT ACTION: land the ledger first (/plan-marshall:plan-orchestrator land; several ledger commits are not on main), then launch PLAN-01-docs-readable: lane Claude Code directly, the prompt in its spec's ## Hand-Off Command, NOT /plan-marshall; one PR per deliverable, merged in order. On the operator's confirmation record queue --transition PLAN-01 --status launched, then running; when its landing arrives in the inbox, run analyze.

ORDER AFTER PLAN-01 (Depends-on lines are the authority; queue-view.md shows admission): PLAN-02 (git-core) and PLAN-05 (git-timestamp), scope 2; PLAN-18 (documents) beside them. Then PLAN-22 domain terms ALONE (after PLAN-02, PLAN-05, PLAN-18): release becomes finalize/version above git-core. Then PLAN-03, PLAN-08 (after PLAN-22), PLAN-04 and PLAN-06 after PLAN-03; PLAN-17 after PLAN-04 and PLAN-06; PLAN-21 after PLAN-17; PLAN-07 and PLAN-11 after PLAN-17 and PLAN-21; PLAN-14, PLAN-15, PLAN-16 in that order; PLAN-19 after PLAN-18 and PLAN-07; PLAN-20 after PLAN-19 and PLAN-16; PLAN-09 after PLAN-08, PLAN-07, PLAN-03; PLAN-10 last (after PLAN-09, PLAN-16, PLAN-20).

STANDING RULES: the owner's no-broad-catch rule of 2026-12-07; no test verifies a document (2026-12-04); breaking API and stored-format changes allowed until 1.0 without migration; domain terms above git-core (draft, save, finalize, version, checkpoint, tag); nothing emitted or landed without the operator's word; scripts run from /home/oliver/git/git-document-repository.
**Phase**: orchestrating
**Archived**: 2 rows in queue/archive/, 2 files in plans/archive/ and 0 charters in workstreams/archive/
**Queue** (staged, in order):
1. PLAN-01 (WS-01)
2. PLAN-02 (WS-02)
3. PLAN-05 (WS-02)
4. PLAN-03 (WS-02)
5. PLAN-08 (WS-04)
6. PLAN-04 (WS-02)
7. PLAN-06 (WS-02)
8. PLAN-07 (WS-03)
9. PLAN-09 (WS-04)
10. PLAN-10 (WS-04)
11. PLAN-11 (WS-05)
12. PLAN-14 (WS-05)
13. PLAN-15 (WS-06)
14. PLAN-16 (WS-06)
15. PLAN-17 (WS-02)
16. PLAN-18 (WS-07)
17. PLAN-19 (WS-07)
18. PLAN-20 (WS-07)
19. PLAN-21 (WS-02)
20. PLAN-22 (WS-07)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| 1 | PLAN-01 | WS-01 | staged | AGENTS.md; README.adoc; doc/; git-core/README.adoc; git-core/doc/; git-directory/README.adoc; git-directory/doc/; git-forms/README.adoc; git-forms/doc/; git-store/README.adoc; git-store/doc/; git-testing/README.adoc; git-testing/doc/; git-timestamp/README.adoc; git-timestamp/doc/ | plan-marshall |
| 2 | PLAN-02 | WS-02 | staged | AGENTS.md; doc/requirements/general.adoc; doc/requirements/git-core.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/test/java/de/cuioss/git/document/core/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/; git-testing/src/ | plan-marshall |
| 3 | PLAN-05 | WS-02 | staged | AGENTS.md; git-timestamp/doc/; git-timestamp/pom.xml; git-timestamp/src/main/java/de/cuioss/git/document/timestamp/; git-timestamp/src/test/java/de/cuioss/git/document/timestamp/ | plan-marshall |
| 4 | PLAN-03 | WS-02 | staged | AGENTS.md; doc/requirements/git-store.adoc; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/pom.xml; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 5 | PLAN-08 | WS-04 | staged | AGENTS.md; doc/README.adoc; doc/adr/; doc/concepts/messaging.adoc; doc/concepts/module-structure.adoc; doc/requirements/git-messaging-inbox.adoc; doc/requirements/git-messaging.adoc; doc/resources/diagrams/ | plan-marshall |
| 6 | PLAN-04 | WS-02 | staged | AGENTS.md; doc/requirements/general.adoc; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/pom.xml; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 7 | PLAN-06 | WS-02 | staged | AGENTS.md; doc/adr/0006-Commits_name_pseudonyms_and_a_pluggable_person_directory_keeps_persons_in_Git_by_default.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; git-directory/doc/; git-directory/pom.xml; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java | plan-marshall |
| 8 | PLAN-07 | WS-03 | staged | AGENTS.md; doc/concepts/data-protection.adoc; doc/concepts/directory-and-catalogs.adoc; doc/requirements/git-directory.adoc; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java | plan-marshall |
| 9 | PLAN-09 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging.adoc; pom.xml | plan-marshall |
| 10 | PLAN-10 | WS-04 | staged | AGENTS.md; doc/requirements/git-messaging-inbox.adoc; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/; pom.xml | plan-marshall |
| 11 | PLAN-11 | WS-05 | staged | AGENTS.md; doc/adr/; doc/concepts/data-protection.adoc; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 12 | PLAN-14 | WS-05 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 13 | PLAN-15 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 14 | PLAN-16 | WS-06 | staged | AGENTS.md; doc/adr/; doc/requirements/git-forms.adoc; doc/resources/diagrams/; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 15 | PLAN-17 | WS-02 | staged | AGENTS.md; doc/requirements/git-store.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/src/main/java/de/cuioss/git/document/forms/CloneReader.java; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/ | plan-marshall |
| 16 | PLAN-18 | WS-07 | staged | doc/README.adoc; doc/adr/; doc/concepts/data-protection.adoc; doc/concepts/directory-and-catalogs.adoc; doc/concepts/git-as-document-persistence.adoc; doc/concepts/schema-driven-documents.adoc; doc/requirements/git-directory.adoc; doc/requirements/git-forms.adoc; doc/requirements/git-store.adoc; doc/resources/diagrams/ | plan-marshall |
| 17 | PLAN-19 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/README.adoc; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-directory/src/test/java/de/cuioss/git/document/directory/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java; git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 18 | PLAN-20 | WS-07 | staged | AGENTS.md; doc/resources/diagrams/; git-directory/src/main/java/de/cuioss/git/document/directory/Catalogs.java; git-forms/README.adoc; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/test/java/de/cuioss/git/document/forms/ | plan-marshall |
| 19 | PLAN-21 | WS-02 | staged | AGENTS.md; doc/adr/; doc/requirements/git-core.adoc; doc/requirements/git-store.adoc; git-core/doc/; git-core/src/main/java/de/cuioss/git/document/core/; git-core/src/test/java/de/cuioss/git/document/core/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/test/java/de/cuioss/git/document/store/ | plan-marshall |
| 20 | PLAN-22 | WS-07 | staged | AGENTS.md; doc/README.adoc; doc/concepts/; doc/requirements/; doc/resources/diagrams/; git-directory/doc/; git-directory/src/main/java/de/cuioss/git/document/directory/; git-forms/doc/; git-forms/src/main/java/de/cuioss/git/document/forms/; git-forms/src/main/java/de/cuioss/git/document/forms/FormsOutcome.java; git-forms/src/main/java/de/cuioss/git/document/forms/Mechanism.java; git-forms/src/test/java/de/cuioss/git/document/forms/; git-store/doc/; git-store/src/main/java/de/cuioss/git/document/store/; git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java; git-store/src/main/java/de/cuioss/git/document/store/Release.java; git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java; git-store/src/main/java/de/cuioss/git/document/store/StoreReferences.java; git-store/src/test/java/de/cuioss/git/document/store/; git-timestamp/doc/; git-timestamp/src/main/java/de/cuioss/git/document/timestamp/ | plan-marshall |
