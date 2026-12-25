# PLAN-24: Logical aliases, links in a path form, and the rollover of an alias (Audit Notary R7)

epic: libraries-iteration-2
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Audit Notary (epic `ui-extensibility`, finding `audit-notary-ui-extensibility-002`, requirement R7; staged by the
operator 2026-12-09) lets an administrator map each content element (a module, a document category, the configuration,
the catalogs, `persons`) to a repository and a path inside it; one repository may hold several elements, and an element
may move to another repository without its links changing. Today (read at `d48de1c`) a document kind names one
repository of the registry by its alias, and a link is `<alias>:<kind>/<id>` or `<catalog>:<id>`. After this plan a
registry entry names a logical alias mapped to a repository and a path, several aliases share a repository with
disjoint paths, a link is a path (`<alias>/<kind>/<id>`, nested by further `/<kind>/<id>` pairs, catalog references as
`catalogs/<catalog>/<id>`), and an alias may roll over to a further repository from a date on, with its links and its
earlier documents kept. Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08, Q36); the old
link form is dropped unless the owner decides otherwise in deliverable 1.

## Deliverables

1. **Concept, decisions and requirements.** The sections of `doc/concepts/schema-driven-documents.adoc` and
   `doc/concepts/git-as-document-persistence.adoc` for logical aliases, the path form of a link and the rollover, and
   the requirements in `doc/requirements/git-store.adoc` and `doc/requirements/git-forms.adoc` (next free numbers).
   Questions the plan puts to the owner through the question tool, one at a time: (a) is the old link form dropped
   (proposed: yes, no migration, as PLAN-22 drops old names); (b) how a link reads a thing inside a document
   (`.../assessment/<ulid>/practice/sm`): the library's parser needs no knowledge of kinds, so the grammar and what
   `#fragment` becomes are fixed here; (c) how a link is resolved across a rollover (Audit Notary proposes: by the index);
   (d) what the retention listing per repository of an alias returns and whether the library deletes anything (it does
   not: deleting a repository is the only deletion it offers). R1's check of a catalog reference (PLAN-20) applies to the
   path form unchanged.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-narrative-styles, pm-documents:ref-asciidoc
   - Persona: documenter
2. **Logical aliases in the registry.** `RepositoryRegistry` and `StoreConfiguration` read an entry as logical alias,
   repository and path; several aliases may share one repository with disjoint paths, an overlap or a duplicate alias is
   refused as `MALFORMED` naming the position of the entry and never a value; a kind (`KindConfiguration` in
   `git-forms`) names a logical alias, and the document layout lives below its path.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **The path form of a link.** `TypedLink` and `LinkTargets` parse and print `<alias>/<kind>/<id>` with nested pairs
   and `catalogs/<catalog>/<id>`; `CatalogResolver` and the catalog references of `git-directory` follow; a malformed
   link is a result naming the field path, never the value.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **The rollover of an alias by date.** An alias may name a further repository and path from a date on; new documents
   are written there, earlier ones stay and stay readable, a link names the alias and is resolved to the repository that
   holds the document (as decided in 1), and the store lists the documents per repository of an alias for the
   retention.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Documentation.** `design.adoc`, `usage.adoc` (the registry entry, the link grammar, the rollover, worked examples
   from tests), `extending.adoc` where a provider is affected, the READMEs and the `AGENTS.md` paragraphs of `git-store`
   and `git-forms`.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Inbound from PR #163's landing (2026-12-16)

Re-read at `491e90ec`: the hypothesis that the in-memory index can answer which repository holds a document key across
several sources is false. `StoreIndex` is the index of one repository (`StoreIndex.java:54`, one alias and one writer at
`open`), its `sources()` are branches of that repository, and `DocumentKey` carries no alias. A lookup across
repositories is new work, with one index per alias as the starting point; the run decides its shape and records it in the landing. PR #163 also
moved every commit and tree read of `BranchHold` to `RepositoryReader`, so deliverable 6 starts from that code (the
merge-restore copy and the merge-base walk, `BranchHold.java:875`, are still its own).

## Inbound from PLAN-09's and PLAN-25's landings (2026-12-22)

`TypedLink` moved to `git-store` (D26, PR #197): it is `de.cuioss.git.document.store.TypedLink`, its `parse` answers a
`StoreResult` (`MALFORMED`), and `git-forms` keeps `INVALID` at the field; deliverable 3 changes it there. PR #191
(`5412d426`) is merged, and PR #199 (`da05a2b5`) put the merge-base walk of `BranchHold` onto
`RepositoryReader.mergeBases` of `git-core` (`BranchHold.java:872`); re-read `BranchHold`, `InCoreMerger` and
`ReferenceUpdates` at `main` before deliverable 6 builds on them. No file surface is added.

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only specific
  expected exceptions, document what propagates, and state on every SPI what an implementation may throw.
- **Owner decisions are applied, not re-asked:** a question no spec settles goes to the owner through the question tool;
  deliverable 1 holds such questions.
- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; use the
  names PLAN-22 introduced.
- **No domain term in a public type:** examples such as `isms` or `samm` live in tests and documents only.
- **Conventions of `AGENTS.md`:** JPMS `module-info.java`, JSpecify `@NullMarked`, results instead of exceptions for
  expected outcomes, `CuiLogger` with a `LogRecord` holder and its holder test, JUnit 5, `cui-test-generator`, EasyMock,
  `DomainTermAbsenceTest`, Javadoc on every public type and method, license headers via `-Ppre-commit`.
  The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile
  stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and
  record the run.
- **Data protection (GDR-NFR-3):** a link may name a person's document; no detail, log line or exception message names a
  link value.
- **Documentation:** requirement in `doc/requirements/`, design in `<module>/doc/design.adoc`; written to the rules of
  PLAN-01 (`doc/README.adoc` style section). No test verifies a document (owner, 2026-12-04).
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands
  in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A test registers two logical aliases on one repository with disjoint paths and refuses an overlapping pair as
  `MALFORMED` with a detail that names the position and no value.
- A test round-trips a document link, a nested link (a thing inside a document) and a catalog reference through the path
  form, and refuses a malformed link as a result naming the field path.
- A test moves an alias to a further repository from a date on: a new document lands there, an earlier document stays
  readable at the old repository, and one link resolves to both; the retention listing names the documents per
  repository.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: a link is `<alias>:<kind>/<id>` or `<catalog>:<id>` (`TypedLink.java` 48, 51, 54; `doc/requirements/git-forms.adoc` 112; `doc/concepts/schema-driven-documents.adoc` 151 at `d48de1c`).
  - verdict: corroborated | checked_at: 3bba92e3 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: TypedLink.java at 28d2f8f2 held the colon form; the landing replaced it (landings/PLAN-24.md)
- OBSERVED: the registry addresses a repository by one alias and answers `find(alias)` (`RepositoryRegistry.java` 33, 80, 130 at `d48de1c`).
  - verdict: corroborated | checked_at: 3bba92e3 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: RepositoryRegistry.java at 28d2f8f2 answered find(alias); the landing replaced it by repositories(alias) and current
- OBSERVED: a kind names a repository alias of the registry (`KindConfiguration.java` 73 at `d48de1c`).
  - verdict: corroborated | checked_at: 3bba92e3 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: KindConfiguration.java at 28d2f8f2: a kind names an alias
- HYPOTHESIS: the registry entry has no path inside the repository — confirm or refute at the entry record of `RepositoryRegistry` and `StoreConfiguration` (verify before building on it).
  - verdict: corroborated | checked_at: 3bba92e3 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: StoreRepository.java at 28d2f8f2 had no path; the landing added path and from
- HYPOTHESIS: the in-memory index can answer which repository holds a document key across several sources — confirm or refute at `StoreIndex` and `DocumentKey` (verify before building on it).
  - verdict: contradicted | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at c0b2d9b7: one alias per index, DocumentKey carries none (rescoped in the inbound of PR 163).
- Verify-first clause: the line numbers Audit Notary cites in its message were read at `0f7c7f8` and have moved since PLAN-01's documents; Audit Notary's statements about its own repository are leads, not facts.
  - verdict: unverifiable | checked_at: c0b2d9b7 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at c0b2d9b7: a caution about another repository.

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-store/README.adoc`
- OBSERVED: `git-forms/README.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc`
- OBSERVED: `doc/concepts/git-as-document-persistence.adoc`
- OBSERVED: `AGENTS.md`
- OBSERVED: `doc/adr/` (re-grounding 2026-12-23)
- OBSERVED: `git-directory/doc/` (re-grounding 2026-12-23)
- OBSERVED: `git-directory/README.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/requirements/git-directory.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/requirements/git-messaging.adoc` (re-grounding 2026-12-23)
- OBSERVED: `git-messaging/` (re-grounding 2026-12-23)
- OBSERVED: `doc/concepts/messaging.adoc` (re-grounding 2026-12-24)
- HYPOTHESIS: `doc/concepts/directory-and-catalogs.adoc` (re-grounding 2026-12-24; if tag references change)
- HYPOTHESIS: `doc/resources/diagrams/tag-catalog-and-search.svg` (re-grounding 2026-12-24; if tag references change)
- OBSERVED: `git-messaging-inbox/` (re-grounding 2026-12-24)

## Dependencies and Sequencing

- Depends on: PLAN-20, PLAN-23, PLAN-30, PLAN-31
- Overlaps with: PLAN-19 and PLAN-20 (the catalog reference and the link field), PLAN-23 (`git-store` sources); it follows all three.
- Adjacent to: PLAN-18's third ADR (two repositories, rotation of `persons`); this plan makes placement an administrator's choice and leaves the rotation as designed.

## Re-grounding at `a6b18dfc` (cleanup, 2026-12-23)

The orchestrator re-read this spec against `main` at `a6b18dfc` (after #197, #199, #204, #206, #208). Where the text above
differs from a point below, the point below applies.

1. Deliverable 3: #208 added tag references `<catalog>:<id>` (`TagCriteria.isReference`, `PersonTags`, stored person tags, GDR-STORE-23); state whether they keep that form or move to `catalogs/<catalog>/<id>`.
2. Deliverable 3: #197 made `git-messaging` a user of `TypedLink` (`MessageBody` holds a `DocumentLink`; `LinkTemplate.java:49-55` fills `{alias}/{kind}/{id}`); the link template handles the nested pairs (GDR-MSG-4).
3. Done when: #199 moved `mergeBases` to `RepositoryReader` (`BranchHold.java:871-872` only delegates); the copies left are `merged` (:825), `baseEntries` (:850) and `threeWay` (:863). `BranchHold.refused` (:905-916) now calls `InCoreMerger.attempt`, which still writes the merged tree and, without a base, the empty tree (`InCoreMerger.java:224`, `:301-305`): the empty-tree question goes to the owner as the PLAN-27 inbound says. The restart of `decide` is at `BranchHold.java:628-629`, the call of the PLAN-27 inbound at `:585`.
4. Beyond the listed surface the narrative needs `doc/adr/` (deliverable 1), `git-directory/doc/` and `git-directory/README.adoc`, `doc/requirements/git-directory.adoc`, `doc/requirements/git-messaging.adoc` and `git-messaging/`.

## Re-grounding at `79ad6a6e` (cleanup, 2026-12-24)

The orchestrator re-read this spec against `main` at `79ad6a6e` (after #211, #212, #218, #220, #224). Where the text above
differs from a point below, the point below applies.

1. Deliverable 3: `CatalogResolver` takes a catalog and an id, never a link text, so its signature stays. The users of the
   text form `<catalog>:<id>` are `TagCriteria.java:201-206`, `DocumentIndex.java:277-304`, `CatalogReferences.java:122` (it
   parses a link field) and :188-193 (tags), and in `git-directory` `TagReferences.java:67-92`, `EntryTags.java:85`,
   `CatalogEntry.java:134`. `LinkTargets` only checks that a target exists.
2. Point 1 of the re-grounding at `a6b18dfc` covers more places now: tag fields of documents (`gdr-tag`, #224), tags of
   catalog entries (#211) and the tags of `DocumentQuery`. `gdr-catalogs` holds catalog names, not links. If tags change
   their form, `doc/concepts/directory-and-catalogs.adoc` (:262, :310, :353) and
   `doc/resources/diagrams/tag-catalog-and-search.svg` change with them. An alias may be named `catalogs` today: reserve it.
3. Deliverable 2: two aliases of one remote are accepted already, and `KindConfiguration.java:339-344` refuses a collection two
   kinds of one physical repository use. Decide that rule per path. Branch names (`refs/heads/<collection>/<id>`) are
   repository-wide, so disjoint paths alone do not keep the working branches of two aliases apart.
4. Deliverable 4: `DocumentIndex` holds one index, one clone and the kinds of one repository, and `LinkTargets` one index per
   alias (`LinkTargets.java:102-125`). An alias over two repositories needs a rule for the document search, the deadlines, the
   transitions and the link check. The counter of a numbered kind lies on its collection branch
   (`TransitionStep.java:297-327`): after a rollover it would start at 1 again and give one link to two entries.
5. Requirements that state today's form: GDR-STORE-23, GDR-STORE-28, GDR-FORMS-8, GDR-FORMS-10, GDR-MSG-4; also
   `doc/concepts/messaging.adoc:58`. Next free: ADR 0017, GDR-STORE-29, GDR-FORMS-21.
6. Never beside PLAN-29 or PLAN-30 (`git-forms`) or PLAN-10 (`git-store`).

## Re-grounding at `7f004e68` (cleanup, 2026-12-24)

After #226 (PLAN-10). `git-forms`, `git-directory`, `git-core` and the sources of `git-messaging` are unchanged since `79ad6a6e`, so
what this spec says of them held there; PLAN-29 (#225) is changing `git-forms` and is read again after its landing. Where the
text above differs from a point below, the point below applies.

1. `git-messaging-inbox` exists. It stores the text form of a document link in every message file (`MessageFile`) and hands
   `TypedLink.DocumentLink` out in `InboxMessage`, `WorkflowTask` and `DueNotification`: the new form changes stored messages
   too, without migration (owner, 2026-12-08, Q36).
2. A fourth collection kind, `DocumentCollection.Kind.PER_KEY` (GDR-STORE-29), keeps one branch per readable key,
   `refs/heads/<collection>/<key>`, with ids `<key>/<ulid>`. The rules for two aliases of one repository and for a rollover cover
   it, and an id with a slash meets the path form of a link.
3. Next free: GDR-STORE-30. ADR 0017 and GDR-FORMS-21 are taken by PLAN-29: read the next free numbers at `main`.
4. **Split on 2026-12-24** (operator): deliverables 6 (`BranchHold`, `InCoreMerger`) and 7 (ignored listed paths) are PLAN-31 now, with
   their "Done when" clauses. What the inbound sections above and the re-groundings say of `BranchHold`, `InCoreMerger`,
   `ReferenceUpdates` and deliverable 6 belongs to PLAN-31. This plan runs after it.

## Re-grounding at `7169aa74` (cleanup, 2026-12-24)

After #225 (PLAN-29), which changed `git-forms`. `git-store`, `git-core` and the main sources of `git-messaging-inbox` are
unchanged since `7f004e68`. Where the text above differs from a point below, the point below applies.

1. In `git-forms` the text form is parsed at `CatalogReferences.java:122` (link fields) and :188 (tags) and checked in
   `DocumentIndex.java:286` (tag criteria); the refusal of a collection two kinds of one repository use is at
   `KindConfiguration.java:343`.
2. The index entry finds tags from the structure of the schema (`SchemaFields`, #225), also for a document that no longer matches
   its schema: a stored tag of the old form is then found or not by its text. State what a search does with one, since there is no
   migration.
3. Next free numbers at `7169aa74`: ADR 0018, GDR-FORMS-22, GDR-STORE-30. PLAN-30 and PLAN-31 run before this plan and may take
   some: read them at `main`.

## Re-grounding at `c0b2d9b7` (cleanup, 2026-12-25)

After #229 (PLAN-31), #227 (PLAN-30) and #230 (quality report). `TypedLink`, `RepositoryRegistry`, `StoreRepository`, `KindConfiguration`,
`git-directory` and `git-messaging` are unchanged since `7169aa74`. Where the text above differs from a point below, the point below
applies.

1. A call writes only the directory of its document or entry (GDR-FORMS-22, `OwnFiles`): with a path below an alias that directory is
   `<path>/<collection>/<id>/`. The prefix rule covers it, also for two aliases whose paths begin alike.
2. `gdr-link`, `gdr-person` and `gdr-catalogs` on an array check every item (`LinkFields`, `CatalogReferences.java:122`, :188); the check of tag
   criteria is at `DocumentIndex.java:319`.
3. `refs/applying/` and `refs/applied/` (`AppliedDrafts`, `StoreReferences`) are named after the branch, as working branches are: point 3 of the
   re-grounding at `79ad6a6e` covers them.
4. Next free numbers at `c0b2d9b7`: ADR 0018, GDR-FORMS-23, GDR-STORE-30.
5. `doc/quality-report/` is on `main`. PLAN-34 fixes, after this plan, what counts as a version tag, and PLAN-35 bounds the walk over a tree: do
   not fix those here. If this plan happens to fix a finding of the report, it marks it there with a line `*Fixed:* #<pull request>, <what
   holds now>` below its severity (operator, 2026-12-25: "update the quality report if done").
6. PLAN-33 runs beside this plan and stays in the package `worktrees` of `git-core`; both edit `AGENTS.md`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-24-logical-aliases-and-path-links.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
