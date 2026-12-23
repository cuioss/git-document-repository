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
6. BranchHold follow-up from PLAN-23's landing (two majors, 2026-12-15): bound the cost of a held branch and take the merge-restore rules from git-core
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
7. A listed path an ignore rule excludes is never left out silently (PLAN-25 landing L3-1, operator 2026-12-22). `WorktreeOperations.commit` with listed paths stages through `AddCommand` without force (`ListedPaths.stage`), so an untracked listed path that `.gitignore` (or `info/exclude`, `core.excludesFile`) excludes is skipped and the call answers `OK` without it, or `NOTHING_TO_COMMIT` when it is the only path. The call refuses such a path before anything is staged, with a detail naming its place in the list and never the path, or stages it deliberately; the plan chooses, states the choice in the Javadoc of `commit`, `git-core/doc/design.adoc` and GDR-CORE-20, and verifies the JGit 8.0.0 `AddCommand` behaviour against its source, naming the version
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc
   - Persona: implementer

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
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`; A test fetches repeatedly onto a branch that stays held and shows, by the number of commits verified or walked, that a later fetch does not verify the whole history again (at c4fcfe23 `BranchHold` line 619 restarts `decide` over the whole history on every fetch and save attempt while the hold lasts); a test shows a merge commit outside the restricted key's paths restored or kept held by the same rule as `InCoreMerger.merge` applies, from one shared implementation in `git-core`, so that `BranchHold.merged`, `threeWay`, `mergeBases` and `baseEntries` (lines 815-906 at c4fcfe23) no longer hold a copy of it, and the check of that merge writes no object into the clone (`BranchHold.refused` line 849 inserts the empty tree and the merged tree today); a test pins the merge rules for a file/directory clash and a mode-only change on both sides; the owner's repository-pattern rule (one shared reader or implementation in git-core) holds for the restore rules.
- A test lists a tracked changed path and an untracked path an ignore rule excludes, and fails at `main` (the call answers `OK` without the ignored path); with the change the call refuses the ignored path before anything is staged, or commits it, as the Javadoc of `commit`, the design of GDR-CORE-20 and GDR-CORE-20 itself state; a second test covers the ignored path listed alone

## Claim Labels

- OBSERVED: a link is `<alias>:<kind>/<id>` or `<catalog>:<id>` (`TypedLink.java` 48, 51, 54; `doc/requirements/git-forms.adoc` 112; `doc/concepts/schema-driven-documents.adoc` 151 at `d48de1c`).
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: TypedLink.java:32, :35, :59, :134, :163; git-forms.adoc:124-125; schema-driven-documents.adoc:160.
- OBSERVED: the registry addresses a repository by one alias and answers `find(alias)` (`RepositoryRegistry.java` 33, 80, 130 at `d48de1c`).
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: RepositoryRegistry.java:41 and :130 find(String alias).
- OBSERVED: a kind names a repository alias of the registry (`KindConfiguration.java` 73 at `d48de1c`).
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: Kind.java:32 and :43; KindConfiguration.java:458-459 refuses an unknown alias.
- HYPOTHESIS: the registry entry has no path inside the repository — confirm or refute at the entry record of `RepositoryRegistry` and `StoreConfiguration` (verify before building on it).
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: StoreRepository.java:41 record (alias, remote, confidentiality, retention) has no path.
- HYPOTHESIS: the in-memory index can answer which repository holds a document key across several sources — confirm or refute at `StoreIndex` and `DocumentKey` (verify before building on it).
  - verdict: contradicted | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at a6b18dfc: StoreIndex.java:55 is the index of one repository; DocumentKey.java:33 carries no alias (already rescoped).
- Verify-first clause: the line numbers Audit Notary cites in its message were read at `0f7c7f8` and have moved since PLAN-01's documents; Audit Notary's statements about its own repository are leads, not facts.
  - verdict: unverifiable | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: a caution about line numbers in another repository (Audit Notary at 0f7c7f8), not a claim about HEAD.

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
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/BranchHold.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/BranchHoldTest.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/InCoreMerger.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/InCoreMergerTest.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/ListedPaths.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/`
- OBSERVED: `git-core/doc/design.adoc` [append]
- OBSERVED: `doc/requirements/git-core.adoc` [append]
- OBSERVED: `doc/adr/` (re-grounding 2026-12-23)
- OBSERVED: `git-directory/doc/` (re-grounding 2026-12-23)
- OBSERVED: `git-directory/README.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/requirements/git-directory.adoc` (re-grounding 2026-12-23)
- OBSERVED: `doc/requirements/git-messaging.adoc` (re-grounding 2026-12-23)
- OBSERVED: `git-messaging/` (re-grounding 2026-12-23)

## Inbound from PLAN-27's landing (2026-12-22)

A follow-up session of the JGit 8.0.0 move, pull request #191 (`fix/branch-hold-merger-resources`, open when this was written,
re-read at `main` before building on it), takes `BranchHold.refused` onto a new public `InCoreMerger.attempt(Repository, baseTree,
ours, theirs)` of `git-core`, which closes the merger's inserter and reader however the merge ends and refuses a tree line
that names no tree. The leak and the missing tree-type check the three-layer reading found in `BranchHold.refused` are
therefore not this plan's. What stays for deliverable 6: (1) #191's description says a merge without a merge base still
inserts the empty tree into the clone (JGit 8.0.0 `ObjectDirectoryInserter.insert` writes a loose object at once), so the
Done-when clause "the check of that merge writes no object into the clone" may not be meetable as written: check it at
`main` after #191 and, if the empty tree stays, put it to the operator before the clause is kept or reworded; (2)
`ReferenceUpdates.run` (`ReferenceUpdates.java:72`, called by `BranchHold.java:590` and `Checkpoints.java:488`) keeps the
conversion of JGit's unchecked parse failures that `RepositoryReader.update` and `delete` hold: take the two callers onto
those, so the conversion lives once (the owner's repository pattern; today both callers force the update, so nothing
escapes). No new surface.

## Dependencies and Sequencing

- Depends on: PLAN-20, PLAN-23
- Overlaps with: PLAN-19 and PLAN-20 (the catalog reference and the link field), PLAN-23 (`git-store` sources); it follows all three.
- Adjacent to: PLAN-18's third ADR (two repositories, rotation of `persons`); this plan makes placement an administrator's choice and leaves the rotation as designed.

## Re-grounding at `a6b18dfc` (cleanup, 2026-12-23)

The orchestrator re-read this spec against `main` at `a6b18dfc` (after #197, #199, #204, #206, #208). Where the text above
differs from a point below, the point below applies.

1. Deliverable 3: #208 added tag references `<catalog>:<id>` (`TagCriteria.isReference`, `PersonTags`, stored person tags, GDR-STORE-23); state whether they keep that form or move to `catalogs/<catalog>/<id>`.
2. Deliverable 3: #197 made `git-messaging` a user of `TypedLink` (`MessageBody` holds a `DocumentLink`; `LinkTemplate.java:49-55` fills `{alias}/{kind}/{id}`); the link template handles the nested pairs (GDR-MSG-4).
3. Done when: #199 moved `mergeBases` to `RepositoryReader` (`BranchHold.java:871-872` only delegates); the copies left are `merged` (:825), `baseEntries` (:850) and `threeWay` (:863). `BranchHold.refused` (:905-916) now calls `InCoreMerger.attempt`, which still writes the merged tree and, without a base, the empty tree (`InCoreMerger.java:224`, `:301-305`): the empty-tree question goes to the owner as the PLAN-27 inbound says. The restart of `decide` is at `BranchHold.java:628-629`, the call of the PLAN-27 inbound at `:585`.
4. Beyond the listed surface the narrative needs `doc/adr/` (deliverable 1), `git-directory/doc/` and `git-directory/README.adoc`, `doc/requirements/git-directory.adoc`, `doc/requirements/git-messaging.adoc` and `git-messaging/`.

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
