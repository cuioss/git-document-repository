# PLAN-30: Documentation structure — requirements on top, specification in the module, every reference updated

epic: libraries-initial-implementation
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Give the documentation the shape the owner asked for on 2026-12-01: the top level `doc/` keeps **requirements, concepts and
architecture decisions** (and the clients and diagrams that belong to them); the **specification** of a module (its design and
behaviour: "the implementation is the specification") lies within the module, in `<module>/doc/`; no document is left at
`doc/specification/`. The numbered requirements (`GDR-*`, 64 sections in seven files today, about 5,700 lines mixed with design text)
are SPLIT: each requirement statement keeps its id and stays on top in `doc/requirements/`, and the design, behaviour and test text
moves to the module (the owner's decision of 2026-12-01: "Split: requirements stay on top, design moves"). Every reference to a moved
document or section is updated, and a check keeps them true. **PLAN-27 and PLAN-16 have landed (2026-12-01, 2026-12-02); held back from `next` until the operator emits it** (they
edit `git-forms.adoc`, `git-directory.adoc`, `general.adoc`, `AGENTS.md` and `module-structure.adoc`, which this plan moves).

## Deliverables

1. The target layout, decided with the owner at the outline BEFORE any move (the question tool), and recorded in `doc/README.adoc` and in
   `AGENTS.md` (a short "Documentation" section). Proposed, to be confirmed or changed: `doc/requirements/general.adoc` (the cross-module
   `GDR-GEN` and `GDR-NFR`, the outcome tables, the dependency rows) and `doc/requirements/<module>.adoc` (one per module, ids kept, anchors
   `[#GDR-…]` kept); per module `<module>/README.adoc` and `<module>/doc/specification.adoc` (design and behaviour, the sections that were
   not a requirement statement), the existing `<module>/doc/LogMessages.adoc` kept; the diagrams of a concept stay in
   `doc/resources/diagrams/`, `store-classes-and-listeners.svg` is a candidate for `git-store/doc/`; the client description
   `doc/clients/pm-mcp-core.adoc` stays. Decide in the same question: new ids for the normative rules that sit today in sections without
   one (`git-store.adoc` Configuration and Bounded reads, `git-directory.adoc` Wiring, the `general.adoc` Test Approach) — each new id is
   appended at the end of its module's list (`numbered without gaps`) and needs the owner's approval; where a requirement that is design
   detail (the analysis named the `git-forms` preamble, `GDR-TSA-2`'s eight RFC rules, `general.adoc` 56-224, the test inventories of
   `git-core.adoc`, `git-testing.adoc`, `git-timestamp.adoc`) goes.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
2. The split and the move, one module at a time, with `git mv` so the history follows the larger part: for each of the seven specification
   documents the requirement statements (the normative bullets, the outcome and table rows that are requirements, the id and title) go to
   `doc/requirements/…`, and the remaining text (rationale, design, examples, JGit citations, test inventories, decision log) goes to
   `<module>/doc/specification.adoc`, each requirement section there pointing back by its id. No statement is lost: a reviewer's table of
   old section → new place is part of the PR description. Where the currency analysis of 2026-12-01 (`epic.md` Open Defects, "documentation
   currency") found the TEXT wrong and the code right, the text is corrected in the same edit (the list is in Claim Labels); where it found
   the CODE wrong or the question open (`GitIdentity` throwing `IOException` against GDR-GEN-3, `INVALID` for a person field, GDR-STORE-19
   "author from the directory", GDR-STORE-3 versus `InCoreMerger`, GDR-STORE-7 expiry, GDR-DIR-3 versus `StoreOutcome`), the requirement
   text is NOT changed to match: it is put to the owner (the question tool) and the answer is recorded.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
3. Every reference: the `xref:` and `<<…>>` links among the documents (about 300 across `doc/`, `README.adoc`, `AGENTS.md`), the module
   `LogMessages.adoc` links, the Javadoc and comments that name `doc/specification/…` (eight Java files), and the TESTS THAT READ A DOCUMENT
   BY PATH: `GitOutcomeSpecificationTest`, `LostRaceSpecificationTest` (it lists four documents and `doc/clients/pm-mcp-core.adoc` and finds
   the reactor root from the working directory), `DirectoryOutcomeSpecificationTest`, `FormsOutcomeSpecificationTest`,
   `StoreOutcomeSpecificationTest` and the `DomainTermAbsenceTest` of `git-forms`, `git-timestamp` and `git-directory` (they read
   `general.adoc` through `..`), the `LogMessagesCatalogueTest`s and `KindConfigurationTest` (the verbatim GDR-FORMS-1 example). A test of one
   module must not reach into the documents of a higher module (`LostRaceSpecificationTest` of `git-core` reads the `git-store` and
   `general` documents today): decide at the outline where such a cross-module listing check lives. The generated
   `.plan/project-architecture/` descriptors are NOT edited by hand. The ids themselves (`GDR-GEN-3` and the others, cited about 2,500 times
   in 268 source files) do not change, so no source file is edited for an id.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer
4. The reference check, so the references stay true (no new dependency; plain file reads in a test): every relative `xref:` and link of a
   `.adoc` file resolves to a file and, where it names one, to an anchor of that file; every `GDR-…` id cited in a source or test file exists
   exactly once in `doc/requirements/`; the ids of each module are numbered without a gap; every module has a `README.adoc` and a
   `doc/` directory; no file under the repository names `doc/specification/` (the epic ledger and `history.md` excepted). Where the check
   lives is decided at the outline: one class per module over its own documents plus the shared helper, or a helper in `git-testing` (a
   new public type there needs the owner's approval and the `GDR-TEST` list of `git-testing` updated).
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core
   - Persona: module-tester
5. The index and the state: `doc/README.adoc` (concepts, requirements, ADRs, clients; the "implemented / planned" sentence the analysis
   found stale: `GDR-TEST-3` and `-4` and the `GDR-STORE-19` interface are built), the root `README.adoc` (the module table the analysis found
   stale for `git-forms` and `git-store`; each module row links its README), `AGENTS.md` ("Current state" paragraph unchanged in content,
   its documentation links and a "Documentation" section added) and `doc/concepts/module-structure.adoc` (links only; its content
   corrections are PLAN-33's).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- Conventions of `AGENTS.md`. No source behaviour changes: Java edits are limited to Javadoc and comments that name a document and to the
  path constants and cross-checks of the tests listed in deliverable 3.
- Every statement about an external product, standard or law cites the source it was checked against (AGENTS.md); a moved statement keeps its
  citation. JGit claims stay as they are in this plan and are re-checked against 7.8.1 by PLAN-33 (a moved citation is not silently changed).
- A requirement statement is moved, never reworded to change its meaning; a text correction named in the Claim Labels is a separate, listed
  edit. A change of a documented behaviour or a new id is put to the owner BEFORE it is written.
- No dependency without the owner's approval (AGENTS.md); do not touch `.github/project.yml`.
- Build only through the canonical commands in `CLAUDE.md` (`verify -Ppre-commit`, `verify`); never `javac` or `mvn` ad hoc. AsciiDoc is
  validated with the documentation tools the project configures (`pm-documents:ref-asciidoc`); a broken xref is a defect, not a warning.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION — the
  question tool names each finding key, the progress record records the selection as `operator-selected: {issue-key}: {reason}`, and the key is
  transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every remaining key
  operator-selected; an `undecidable` read blocks.
- Review lessons of the epic: a rule that a spec states needs a test that fails when the rule is removed (deliverable 4 is that test for the
  documentation rules); a document that a test reads is moved in the same commit as its test.

## Done when

- `verify` passes at the plan's head with the reference check of deliverable 4 green, and `git grep "doc/specification"` finds nothing
  outside the epic ledger and `history.md`.
- `doc/` holds `requirements/`, `concepts/`, `adr/`, `clients/` and `resources/` and no `specification/`; every module has `README.adoc` and
  `doc/specification.adoc`; every `GDR-` id of the old documents exists once in `doc/requirements/` (the reviewer's old → new table in the PR
  body shows no id lost) and the decision of deliverable 1 is recorded in `doc/README.adoc` and `AGENTS.md`.
- The Sonar open-finding read at the head (open new-code issues plus security hotspots to review, and the rules left open) is `0` or every key is
  operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `doc/specification/` holds seven documents (`general` 613 lines, `git-core` 1190, `git-directory` 424, `git-forms` 1307, `git-store` 1517,
  `git-testing` 277, `git-timestamp` 432; 5,760 in all, after PLAN-27 and PLAN-16 grew three of them) with 64 anchored requirement sections (`GDR-GEN`/`GDR-NFR` 8, `GDR-CORE` 15, `GDR-DIR` 7, `GDR-FORMS` 9,
  `GDR-STORE` 19, `GDR-TEST` 4, `GDR-TSA` 2), re-read at `2036ac3` by `find`, `wc -l` and `grep '^\[#GDR-'` (cleanup of 2026-12-02; the counts at `a8a53a7` were 597, 275 and 1066 for the three).
  - verdict: corroborated | checked_at: 2036ac3d3e19c24d9715dc2e629e1e81aa0bb081 | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 2036ac3: find and wc -l over doc/specification (613, 1190, 424, 1307, 1517, 277, 432 = 5760 after PLAN-27 and PLAN-16) and grep of the [#GDR- anchors per file (8, 15, 7, 9, 19, 4, 2 = 64); the spec text carries the new counts
- OBSERVED: the tests that read a document by path are the ones listed in deliverable 3 (`git grep 'specification' -- '*/src/test/**'` at `a8a53a7`), and
  no module has a `README.adoc` today (`ls <module>` at `a8a53a7`); `git-core`, `git-store`, `git-forms`, `git-timestamp` and `git-directory` each hold only
  `doc/LogMessages.adoc`, and `git-testing` has no `doc/` at all.
  - verdict: corroborated | checked_at: 2036ac3d3e19c24d9715dc2e629e1e81aa0bb081 | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 2036ac3: the Path.of readers of a spec are GitOutcomeSpecificationTest, LostRaceSpecificationTest, DirectoryOutcomeSpecificationTest, FormsOutcomeSpecificationTest, StoreOutcomeSpecificationTest, the DomainTermAbsenceTest of git-forms, git-timestamp and git-directory, and KindConfigurationTest (comment); no module has a README.adoc, five have doc/LogMessages.adoc, git-testing has no doc/
- OBSERVED: the text corrections the currency analysis of 2026-12-01 settled as "text wrong, code right", to be made in the split (each re-read in the
  code by the orchestrator or by the leaf at the file and line named): `general.adoc` intro (GDR-STORE-15 to -19, `rfc3161`, the `git` provider and
  `GDR-TEST-3`/`-4` are implemented, 21-23, 8-9) and GDR-GEN-1 (JGit 7.8.1 resolves, `pom.xml` 42-46; EasyMock omitted from the `git-testing`
  row, 154, 205-206); GDR-GEN-2 and the Test Approach (CI also builds Java 27, `.github/project.yml` 15; `AGENTS.md` is the owner's open question and is
  not changed here); GDR-NFR-1 (the test bound is 16 MiB); `git-store.adoc` GDR-STORE-6 bullet 2 (the tag delete is best effort), GDR-STORE-10
  bullet 2 (a `VirtualMachineError` propagates), GDR-STORE-2 naming (a repeated collection names the collection), GDR-STORE-3 last bullet (the
  outcome list is incomplete) and its `save.max-attempts` row, GDR-STORE-14 CI pin (`maven.yml` 22 pins v0.47.0), the intro ("Planned is
  GDR-STORE-19"), GDR-STORE-15 selection outcomes; `git-core.adoc` GDR-CORE-3 bullet 3 (only mirrored namespaces are restored) and GDR-CORE-1 (the
  JVM-wide `SystemReader` limit in the bullets); `git-forms.adoc` preamble (`@SuppressWarnings` occurs five times) and GDR-FORMS-5 (the
  `LinkTargets` argument); `git-testing.adoc` ("no consumer yet" is false: five modules depend on it); `git-timestamp.adoc` (`TSA_NAME_MISMATCH` is a
  detail constant, the outcome is `SIGNATURE_INVALID`); `git-directory.adoc` GDR-DIR-4 (a bad `erasures.yaml` item empties the file: **settled by PLAN-16**, which reads the file item by item, re-read at `2036ac3`; instead the Configuration row of `directory.confirmation-interval` (`git-directory.adoc` 44-47) omits the third refusal the code makes, a period beyond the range of a date, `CONFIRMATION_INTERVAL_OUT_OF_RANGE`, `DirectoryConfiguration` 85-86 and 196-198).
- OBSERVED: the items the analysis could not settle as text errors and that the owner decides (deliverable 2): `GitIdentity.abbreviate`, `lookup`, `resolution`
  and `candidates` declare `throws IOException` against GDR-GEN-3 (`GitIdentity.java` 150, 218, 260, 275, re-read); `FormsOutcome` 32 and
  `general.adoc` 381 say `INVALID` is raised "by a person field without a known pseudonym" and `git-forms` main code has no such check (re-read: no
  pseudonym handling in `FormsOutcome`'s users); `git-store.adoc` GDR-STORE-19 says the author pseudonym "must come from" the `PersonDirectory`, and
  `git-store` main code never reads the selected provider (`git grep 'persons()' git-store/src/main` finds nothing, re-read); GDR-STORE-3 bullet 1 says
  the save is "a squash merge in core" while only `DocumentRelease` calls `InCoreMerger` (`git grep InCoreMerger`, re-read); GDR-STORE-7 reads as automatic
  expiry while `expireDrafts(now)` is caller-driven; GDR-DIR-3 needs the outcomes `ENTRY_REQUIRED` and `NOT_BINDABLE` that `StoreOutcome` does not have
  (a question of PLAN-16, which runs now).
- HYPOTHESIS: a split by "the normative bullets are the requirement, the rest is design" is stable enough to do by hand per section; confirm at the
  outline by splitting `git-testing.adoc` (277 lines, four requirements) first and showing it to the owner.
- HYPOTHESIS: Maven does not need the documents (no site, `pages.deploy-at-release: false`), so a module's `doc/` needs no resource configuration;
  confirm that `./mvnw verify` of a module does not package or read `doc/` except through the tests that read it by path.

## Expected Surface

- OBSERVED: `doc/`
- OBSERVED: `README.adoc`
- OBSERVED: `AGENTS.md`
- OBSERVED: `git-core/`
- OBSERVED: `git-testing/`
- OBSERVED: `git-store/`
- OBSERVED: `git-forms/`
- OBSERVED: `git-timestamp/`
- OBSERVED: `git-directory/`

## Dependencies and Sequencing

- Depends on: PLAN-27 (**shipped 2026-12-01, PR #100 `4f139e7`, `landings/PLAN-27.md`**: it edited `git-forms.adoc` (+275 lines), `schema-driven-documents.adoc`, `general.adoc`, `AGENTS.md`, `module-structure.adoc`;
  the line numbers the analysis cited at `a8a53a7` have moved, so every claim is re-read at the outline; the sentence `git-forms.adoc` 1004-1005 "the checks read only the parts of the stages" is wrong, `StageChecks.tipData` reads every split part, and is corrected when the text moves) and PLAN-16 (running 2026-12-01: edits `git-directory.adoc`, `module-structure.adoc`, `AGENTS.md`,
  `doc/README.adoc`, `git-directory/`): this plan moves and splits those documents, so it starts after both have landed — strictly sequential, never beside them.
- Followed by: PLAN-34 (the module documentation of all six modules that fills the new `<module>/doc/`) and PLAN-33 (concepts and ADRs), each of which needs the
  layout this plan decides.
- Adjacent to: the consumer repository `cuioss/Audit-Notary`, whose documentation links into this one "only to concepts and specifications, so keep their
  addresses stable" (`AGENTS.md`): the moved addresses are listed in the PR body so the consumer can update its links, and a redirect note stays in
  `doc/README.adoc` for one release.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-30-docs-restructure.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
