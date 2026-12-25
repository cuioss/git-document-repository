# PLAN-29: Personal data marked in a schema

epic: libraries-iteration-2
workstream: WS-05

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

A schema can mark a field of a document as personal data with the annotation keyword `"gdr-personal": true`. The library
then keeps the value out of its listing output and finds the documents that hold one, so an application can answer an
erasure request. Today no schema can say it: the libraries rely on fields holding pseudonyms
(`doc/concepts/data-protection.adoc`, "Pseudonyms in Commits and Documents") and nothing shows an operator where a
document departs from that. Source: contract D7 of the finding `data-contracts-ingestion-2026-12-14-001`; the owner took it
into this epic on 2026-12-23. The mark supports a control; it does not prove lawful processing, and the documents say so.

## Deliverables

1. **The decision and the requirements.** Write the owner decisions below
   down: a new requirement of the group `GDR-FORMS` (the next free number on `main`), the concept
   `doc/concepts/data-protection.adoc` and an ADR where a decision settles an alternative (the next free number on `main`;
   an amendment of ADR-0006 if that fits better). The concept states what the mark does and what it cannot do: a content
   repository is never rotated, so a value cleared from a document stays in every earlier commit and version until the
   repository is deleted after its retention period, as the concept says today for an attached file.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
2. **The keyword.** `gdr-personal` is a boolean annotation keyword beside `gdr-split` and `gdr-title` (`FormSchema`,
   checked in `SchemaChecks`); a value that is no boolean is `MALFORMED`. It may stand on a property at any depth, also below
   `items` and behind a `$ref`, and covers everything below it. `FormSchema` answers the marked locations of the kind.
   PLAN-16 deliverable 7 reserves the prefix `gdr-`: the keyword joins the known ones there.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Marked values stay out of what the library shows.** `ListDocuments` never prints a marked name field, also not with
   `--names`; the library's index entry for documents (PLAN-20 deliverable 2) holds no marked value; no result detail,
   exception message, log message or commit message carries one, the messages of the schema validator included. Where that
   holds already, a test shows it for a marked field.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. **Finding them for an erasure request.** A criterion of the document search (PLAN-20 deliverable 3) answers the documents
   that hold a value in a marked field, and the hit names the JSON Pointers of those fields, never a value. The library
   changes no document: the application clears a field with an ordinary save. A document that cannot be read fails the search as
   PLAN-20 defines, so no document is left out silently.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Documentation.** `git-forms` `design.adoc`, `usage.adoc` (marking a field, answering an erasure request, the limits,
   each example from a test), `extending.adoc` (its list of the keywords of `git-forms`), the README and the `AGENTS.md`
   paragraph.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
6. The four-eyes rule sees every performed transition it names, and the documents of the rules for every writer are true (landings/PLAN-16.md M1 to M5; lines at `9a7e031a`). (a) A transition that a `distinct-from` names and whose save changes nothing answers `Performed` without a commit (`UnchangedSave.verifySaved`), so no `Actor` is recorded, the same person may perform the guarded transition, and `VerifyFourEyes` reports nothing. Decided (owner, 2026-12-24): such a call is refused as a result that says nothing was recorded, and the usage guide advises a state of its own for a sign-off without edits. The same transition with edits stays allowed. (b) `TransitionContext.draftHoldsContent` (:119-139) compares the draft with what the save applies: the changes since the applied draft when the draft descends from it (`SaveTrees.changes` of `git-store`), else since the merge base; `design.adoc`:1457 is then true. (c) The reviewed commit is passed per call (`Change.reviewed`) and declared nowhere: `usage.adoc`:370, `extending.adoc`:315, ADR 0016 (:9, :188), `git-forms/README.adoc`:30; ADR 0016:189 says what `Attachments` checks and when. (d) `usage.adoc`:928 names the retry after a finalize that failed after its save: the commit first reviewed, not the current tip. (e) `design.adoc`:2697, the Javadoc of `Workflow.REOPEN_ID` and ADR 0016:210 do not say that only the library can write `Transition: gdr-reopen`: a caller of `StoreWriter` can, through `Attestation.operation`
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer
7. The fields a schema marks are found from the structure of the schema, so a document that no longer matches its schema stays searchable (landings/PLAN-20.md M2; owner decision 5; lines at `79ad6a6e`). `DocumentEntries.tags` (:196-205) tells no tags for data the schema refuses, and `DocumentIndex.matches` (:333) then fails every search with tag criteria as `MALFORMED`. The tag fields are read from the schema's structure and the data, through `properties`, `items` and references, by the lookup deliverable 2 builds for `gdr-personal`; the criterion of deliverable 4 uses it too. A search fails as `MALFORMED` for a document that cannot be decoded only. Where the structure alone does not tell whether a field applies (`oneOf`, `anyOf`, `if`), the run states the rule it takes: a value is counted rather than left out. What a save checks stays as it is
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer

## Owner decisions (2026-12-23 and 2026-12-24, binding, do not ask again)

1. **An erasure request:** the library only finds the marked fields. The application clears them with an ordinary save, and
   the history keeps the earlier values. The library offers no write that clears marked fields.
2. **The name field (`gdr-title`) may be marked.** The name is then missing from the listing and the index entry; the
   application reads it from the document.
3. **The search is not limited to one person.** A marked field holds free text, so the library cannot tell whose data it is:
   the search answers every document with a marked value and combines with the other criteria of `DocumentQuery`. A
   criterion over `gdr-person` fields is not part of this plan.
4. **A schema without any mark means "not stated",** not "holds no personal data". The guide says so; there is no store
   option for it.
5. **A document that no longer matches its schema stays searchable** (2026-12-24): marked and tag fields are found from the
   structure of the schema, not from a successful validation. A search fails only for a document that cannot be decoded.
6. **A mark on a field that is also a deadline field or a tag field is refused** (2026-12-24): `MALFORMED` when the
   definition is loaded, naming the position, because the index holds the values of both. The name field stays allowed
   (decision 2).

## Standing Constraints

- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value of a document.
- **Owner decisions are asked, not taken,** where this spec does not settle them; requirements change on the owner decisions
  above only.
- **No legal claim without a source.** Every statement about the GDPR or the BDSG cites the text it was checked against
  (`AGENTS.md`, _Project_); the concept stays a technical assessment, not legal advice.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **Domain terms** above `git-core` (ADR-0011); every search is a `find` over a query record (ADR-0010).
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history.
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- **Wait for the review bots' reviews of the final head** and run the review gate after them, before the merge is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The six owner decisions are in the requirements and the concept.
- A test per deliverable 2 to 4 fails without the change: a mark that is no boolean is refused; a marked property below
  `items` and one behind a `$ref` are answered as marked; `ListDocuments --names` leaves out a marked name; the search
  answers a document with a marked value and its pointer, and leaves out one whose marked field is absent.
- A test with a distinct value in a marked field shows it in no result detail, exception message, log message or commit
  message of a save that succeeds and of one the validation refuses.
- `extending.adoc` names every keyword and format of `git-forms`.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- Tests that fail at `9a7e031a`: a person performs a self-loop transition named by a `distinct-from` without edits and cannot then perform the guarded transition with the first call reported as performed; after a save that kept a newer draft, a call without edits whose draft adds no content is not asked for the right of the state, and one whose draft takes the saved content back is asked for it and does not end as `CONFLICT` for a holder of the right; the statements named in (c), (d) and (e) are corrected
- Tests that fail at `79ad6a6e`: a stored document whose data the current schema refuses (a removed enum value, a property that is no longer allowed) is found by a tag it holds and does not end a search it does not match; the same document is found by the criterion of deliverable 4; a document that cannot be decoded still fails the search naming its key. A test shows that `Definition.of` refuses a schema that marks a deadline field or a tag field with `gdr-personal`, naming the position

## Claim Labels

- OBSERVED: `gdr-split` and `gdr-title` are the only annotation keywords; `FormSchema.java:91`, `:94`, checked in
  `SchemaChecks.checkOwn` (:280, :283), at `9ec6ac77`.
  - verdict: contradicted | checked_at: 79ad6a6e | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at 79ad6a6e: a third keyword gdr-catalogs exists, FormSchema.java:104, :110 (#224); see re-grounding point 1.
- OBSERVED: a name is printed by `ListDocuments` only with `--names` and kept by `Stages.Entry.name()`
  (`ListDocuments.java:94`, `Stages.java:174`), at `9ec6ac77`.
  - verdict: contradicted | checked_at: 79ad6a6e | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at 79ad6a6e: Stages.Entry is gone; the name is DocumentEntry.name(), DocumentEntries.java:132; ListDocuments.java:127, :455 hold the --names half; see re-grounding point 3.
- OBSERVED: the concept says documents name no person, have no encrypted field type, and no rotation applies to a content
  repository (`doc/concepts/data-protection.adoc`), at `9ec6ac77`.
  - verdict: corroborated | checked_at: 79ad6a6e | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 79ad6a6e: data-protection.adoc:31, :38, :154.
- HYPOTHESIS: PLAN-16 deliverable 7 (the prefix `gdr-` reserved) has landed; confirm at `SchemaChecks.java`.
  - verdict: corroborated | checked_at: 79ad6a6e | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 79ad6a6e: FormSchema.java:110, LinkFields.java:67, SchemaChecks.java:350-358.
- HYPOTHESIS: PLAN-20 (the library index entry, `DocumentQuery`, its `Finder`) has landed; confirm in
  `git-forms/src/main/java/de/cuioss/git/document/forms/`.
  - verdict: corroborated | checked_at: 79ad6a6e | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 79ad6a6e: landed with #224: DocumentEntry.java:56, DocumentQuery.java:52, DocumentIndex.java.
- HYPOTHESIS: a message of the JSON Schema validator can quote a value of the data; confirm or refute at
  `SchemaValidator.java` before scoping deliverable 3.
  - verdict: contradicted | checked_at: 79ad6a6e | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at 79ad6a6e: SchemaValidator.java:52-54: the messages of the library are never used; see re-grounding point 2.

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-forms/README.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc`
- OBSERVED: `doc/adr/`
- OBSERVED: `doc/README.adoc`
- OBSERVED: `AGENTS.md`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/UnchangedSave.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionContext.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/FourEyesTest.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/StateRightOnDraftContentTest.java`
- OBSERVED: `doc/adr/0016-Workflow_features_are_defined_by_the_application_and_placed_by_one_rule.adoc`
- HYPOTHESIS: `doc/requirements/general.adoc` (re-grounding 2026-12-24; if an outcome constant is added)
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentEntries.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/DocumentSearchTest.java`

## Dependencies and Sequencing

- Depends on: PLAN-16, PLAN-20
- Overlaps with: PLAN-24 (`git-forms` main sources, tests and documents, `doc/adr/`); never beside it. Either order works.
- Overlaps with: PLAN-30 (`git-forms` main sources, tests and documents); never beside it. Either order works.
- Adjacent to: `git-directory` (person entries, contacts and tags have their own rules, GDR-NFR-3) and `git-store` (the
  attestation trailers); both stay untouched.

## Re-grounding at `79ad6a6e` (cleanup, 2026-12-24)

The orchestrator re-read this spec against `main` at `79ad6a6e` (after #211, #212, #218, #220, #224). Where the text above
differs from a point below, the point below applies.

1. Deliverable 2: the annotation keywords are `gdr-split`, `gdr-title` and `gdr-catalogs` (`FormSchema.java:94`, :97, :104; the
   list `KEYWORDS` :110; checked in `SchemaChecks.java:298-319`). `SchemaChecks.checkMark` (:570) admits a mark on a typed
   top-level property only, so it does not serve a mark at any depth.
2. Deliverable 3, validator: it already uses none of the library's own messages; a violation names a JSON Pointer, a number or a
   type name (`SchemaValidator.java:52-54`). A test for a marked field is enough. A pointer can still hold a key of the data
   below a free-form map: decide and state what a violation and a hit name there.
3. Deliverable 3, index: `Stages.Entry` and `Deadlines.Entry` are gone. `DocumentEntry` holds the name, the values of the
   deadline fields (`deadlineFields`) and the tags (`tags`), and a hit's `Due.due` follows from a deadline field: owner decision 6 refuses a mark on either.
4. Deliverable 4: `DocumentQuery` has kind, state, tags, due and open stages; `DocumentIndex.Hit` has key, entry and due. The
   search reads the index only, so `DocumentEntries` computes the pointers and the entry holds them. A document whose stored
   data do not match the schema is searched all the same (owner decision 5, deliverable 7). The search covers
   the current state of a document, no draft and no earlier version; a narrative and `report.adoc` are outside what a schema
   mark covers. The guide says both.
5. Deliverable 6 (b): `SaveTrees` is package-private in `git-store`. Use `RepositoryReader.changes` of `git-core` with
   `StoreReferences.APPLIED`, so `git-store` stays untouched. `draftHoldsContent` is `TransitionContext.java:119-141`, the
   design sentence :1454-1459. Keep the read reusable: PLAN-30 also needs the files a draft changes.
6. Deliverable 6 (c) to (e), lines now: `usage.adoc` :371, `extending.adoc` :327-329, `README.adoc` :32-34, ADR 0016 :9, :188-189
   and :210-211, `usage.adoc` :1018-1019, `design.adoc` :2913-2914, `Workflow.java` :119-122. `Attachments` checks the frozen state
   and the right before it writes the draft, never on an attempt of a save (`Attachments.java:281-305`).
7. `extending.adoc` :314-316 names every keyword and format already; `gdr-personal` is what is left to add.
8. A new constant of `FormsOutcome` (deliverable 6 (a)) also goes into the list of `doc/requirements/general.adoc` :193-229.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-29-personal-data-in-schemas.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
