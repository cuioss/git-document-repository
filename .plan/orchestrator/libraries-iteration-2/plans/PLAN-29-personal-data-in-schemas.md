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

1. **The decision and the requirements.** Put the owner questions below through the question tool first, then write the
   answers down: a new requirement of the group `GDR-FORMS` (the next free number on `main`), the concept
   `doc/concepts/data-protection.adoc` and an ADR where the answers settle an alternative (the next free number on `main`;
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

## Owner questions (ask before deliverable 1, each with the recommendation)

1. **What does an erasure do with a marked field?** Recommended: the library only finds it, the application clears it with an
   ordinary save, and the history keeps it. Alternative: the library offers a write that clears every marked field of a
   document.
2. **May the name field (`gdr-title`) be marked?** Recommended: yes; the name is then missing from the listing and the index
   entry, and the application reads it from the document. Alternative: the combination is `MALFORMED`.
3. **How is a search limited to one person?** A marked field holds free text, so the library cannot tell whose data it is.
   Recommended: the search answers every document with a marked value, and combines with the other criteria of
   `DocumentQuery`; a pseudonym is found through `gdr-person` fields only if the owner wants that criterion as well.
4. **Does a schema without any mark mean "holds no personal data" or "not stated"?** The finding proposed a store option for
   it. Recommended: "not stated", said in the guide, with no option.

## Standing Constraints

- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value of a document.
- **Owner decisions are asked, not taken,** where this spec does not settle them; requirements change on the owner's answers
  to the questions above only.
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
- The owner's answers to the four questions are in the requirement and the concept, with their date.
- A test per deliverable 2 to 4 fails without the change: a mark that is no boolean is refused; a marked property below
  `items` and one behind a `$ref` are answered as marked; `ListDocuments --names` leaves out a marked name; the search
  answers a document with a marked value and its pointer, and leaves out one whose marked field is absent.
- A test with a distinct value in a marked field shows it in no result detail, exception message, log message or commit
  message of a save that succeeds and of one the validation refuses.
- `extending.adoc` names every keyword and format of `git-forms`.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `gdr-split` and `gdr-title` are the only annotation keywords; `FormSchema.java:91`, `:94`, checked in
  `SchemaChecks.checkOwn` (:280, :283), at `9ec6ac77`.
- OBSERVED: a name is printed by `ListDocuments` only with `--names` and kept by `Stages.Entry.name()`
  (`ListDocuments.java:94`, `Stages.java:174`), at `9ec6ac77`.
- OBSERVED: the concept says documents name no person, have no encrypted field type, and no rotation applies to a content
  repository (`doc/concepts/data-protection.adoc`), at `9ec6ac77`.
- HYPOTHESIS: PLAN-16 deliverable 7 (the prefix `gdr-` reserved) has landed; confirm at `SchemaChecks.java`.
- HYPOTHESIS: PLAN-20 (the library index entry, `DocumentQuery`, its `Finder`) has landed; confirm in
  `git-forms/src/main/java/de/cuioss/git/document/forms/`.
- HYPOTHESIS: a message of the JSON Schema validator can quote a value of the data; confirm or refute at
  `SchemaValidator.java` before scoping deliverable 3.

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

## Dependencies and Sequencing

- Depends on: PLAN-16, PLAN-20
- Overlaps with: PLAN-24 (`git-forms` main sources, tests and documents, `doc/adr/`); never beside it. Either order works.
- Adjacent to: `git-directory` (person entries, contacts and tags have their own rules, GDR-NFR-3) and `git-store` (the
  attestation trailers); both stay untouched.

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
