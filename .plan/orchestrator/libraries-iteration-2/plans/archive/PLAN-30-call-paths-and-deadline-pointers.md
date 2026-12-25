# PLAN-30: A call writes only its own document, and deadline fields inside a part

epic: libraries-iteration-2
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Two gaps the landing of PLAN-16 (#220) left open, both decided by the owner on 2026-12-24.

A call of `git-forms` names one document or entry, and its checks read the directory of that one. The paths of its edits, and
of the caller's draft, are not restricted to that directory: a file of another document or entry there is saved without the
other one's frozen state, rights, reviewed commit and four-eyes rule (`git-forms/doc/design.adoc`, GDR-FORMS-17, _Limits_, at
`9a7e031a`). And `field` and `met-by` of a deadline name a top-level property only, while Audit Notary's concept names a field
inside a part, `/triage/aware-at` (`doc/concepts/category-incident-reports.adoc:84-86`, `:255` there).

## Deliverables

1. **A call writes only the files of its document or entry.** Every write path of `git-forms` (`perform`, `complete`, `reopen`,
   `intermediate-save`, `Attachments`) refuses, as a result, an edit or a changed draft file outside the directory of the
   document or entry the call names, with nothing pushed. The refusal holds on every attempt of a save, so a draft written
   after the check, through `StoreWriter.draft` or `Binaries`, does not slip past; it names no path. The library's own writes
   stay possible: the counter of a numbered kind, and the move of a new entry from its ULID directory to that of its number.
   A finalize that merges a working branch into `main` brings no file of another document that a call of `git-forms` put there.
   The mechanism lies in `git-forms`, on the view a `SaveStep` gets on every attempt (re-grounding at `79ad6a6e`, point 1);
   `git-store` stays untouched, since PLAN-31 changes it at the same time. A write path that view does not cover goes to the owner
   through the question tool. A caller of `StoreWriter` that declares nothing keeps today's behaviour, as
   `git-directory` does for persons and catalogs.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A deadline field inside a part.** `field` (with and without `offset`) and `met-by` take a JSON Pointer (RFC 6901) into the
   data joined with its parts, for example `/triage/aware-at`; a plain name stays the top-level property of that name. A
   malformed pointer is `MALFORMED` at load, naming its position and never its text. The check of the format for an `offset`
   follows the pointer through `properties` and references. A pointer that meets no value gives no deadline, as an absent field
   does. The index entry holds the values under the names the workflow uses.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Documentation.** The requirements on the owner's word of 2026-12-24: the restriction of deliverable 1 (`git-forms.adoc`) and the pointer in GDR-FORMS-6. The limits in `design.adoc` (GDR-FORMS-17) and
   `usage.adoc` ("Pass only paths of that directory", "is a top-level property of the document's data") go. `design.adoc`,
   `usage.adoc` and `extending.adoc` of `git-forms` where they are affected, ADR 0016, Javadoc and the `AGENTS.md` paragraphs.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
4. A field format of the library checks every value it is declared on, and two statements of `git-forms` are true (landings/PLAN-20.md M1 and m1, landings/PLAN-29.md m2; lines at `79ad6a6e`). (a) `gdr-link`, `gdr-person` and `gdr-catalogs` on an array are accepted and check nothing: `LinkFields.collect` (:81-92) takes a location only when its value is a string, and `SchemaChecks.checkCatalogs` (:327-337) asks for the format and not for the type. The items are checked as those of `gdr-tag` are (`collectTags`, :105-126), each error at the pointer of the item, with the restriction, the retired target and the membership check. (b) `git-forms/doc/design.adoc`:253-254 (at `7169aa74`) quotes a detail of `gdr-personal` the code does not have; the message is `gdr-personal: on a schema that marks no field`. (c) `DocumentIndex.find` asks for staleness (:226) before it takes the view (:241), so a refresh between them can give `OK` with older entries: the search answers from a view it knows to be current, and `design.adoc`:2377-2378 says what holds
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer
5. One unreadable earlier version no longer ends the due search, as the inbox already has it (landings/PLAN-10.md m6; lines at `7f004e68`). (a) `Deadlines.entered` (:203-228, `holdsState` :248) answers `MALFORMED` for a version of `document.yaml` in the current run of the state that it cannot decode, so every search with `dueAtOrBefore` over a kind with a `within` or `review-interval` rule fails until that document leaves the state, also after a repair. Such a version neither ends the run nor dates it, as `DocumentHistory` of `git-messaging-inbox` does already; a history or a blob that Git cannot read stays a failure, and so does a current document that cannot be decoded. `DueNotificationsTest.namesABrokenVersionOfTheState` pins the old answer and changes, with _Limits_ in `git-messaging-inbox/doc/usage.adoc`:248 and `design.adoc`:298.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: implementer

## Owner decisions (2026-12-24, binding, do not ask again)

1. A call is limited to the files of its own document or entry (instead of keeping the documented limit).
2. `field` and `met-by` take a JSON Pointer (instead of Audit Notary keeping its inputs at the root).

## Standing Constraints

- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value or a path of a document.
- A question this spec does not settle goes to the owner through the question tool.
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
- Tests that fail at `9a7e031a`: a call on one entry of a numbered kind whose edits, and one whose draft, hold a file of another
  entry that is frozen is refused with the target branch unchanged; the same for a per-document kind, with `main` unchanged
  after its finalize; a draft file outside the directory written between the check and the save is refused on the attempt; a new
  entry still gets its number, its counter and its moved files.
- A test that fails at `7169aa74`: a transition a `distinct-from` names is performed with an edit outside the directory of the
  document only; it is refused and nothing is pushed (landings/PLAN-29.md m1: today it is performed, writes a commit the
  four-eyes rule does not read, and the same person may approve).
- Tests that fail at `9a7e031a`: a deadline with `field: /triage/aware-at` and an `offset` is due over the index, with the part
  inline and split, and ends with a `met-by` pointer; a pointer to a property that is no date is refused at load; a plain name
  still works.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- Tests that fail at `79ad6a6e`: a schema with `gdr-link` and `gdr-catalogs` on an array refuses an item of another catalog, a retired item newly entered and a text that is no link, each at the pointer of the item and without its value; `gdr-person` on an array refuses an item that is no current member; a search during which a refresh leaves a source unread after the first staleness check does not answer `OK` from it
- Tests that fail at `7f004e68`: a document whose earlier version within the state cannot be decoded is answered by a due search with the instant it entered the state, over the document search and over `DueNotifications`; a current document that cannot be decoded still fails it.

## Claim Labels

- OBSERVED: neither `git-forms` nor the store restricts the paths of a call or a draft (`git-forms/doc/design.adoc`,
  GDR-FORMS-17, _Limits_), at `9a7e031a`.
  - verdict: corroborated | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 7169aa74: git-forms/doc/design.adoc:2916-2921.
- OBSERVED: the field of an offset is looked up among the top-level `properties` only
  (`DocumentTransitions.java:731-766`, `Workflow.java:708`), at `9a7e031a`.
  - verdict: corroborated | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 7169aa74: DocumentTransitions.java:737, :776; design.adoc:1898, :1956.
- HYPOTHESIS: PLAN-20 (the library index entry in place of `Deadlines.Entry`, the document search) has landed; confirm in
  `git-forms/src/main/java/de/cuioss/git/document/forms/` and build deliverable 2 on it.
  - verdict: corroborated | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 7169aa74: landed with #224, extended by #225: DocumentEntry.java.
- HYPOTHESIS: the per-attempt view of a `SaveStep` does not show which paths the save changes; confirm at `SaveStep.java`
  before choosing the mechanism of deliverable 1.
  - verdict: contradicted | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at 7169aa74: SaveStep.java unchanged; see re-grounding at 79ad6a6e point 1.

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/adr/0016-Workflow_features_are_defined_by_the_application_and_placed_by_one_rule.adoc`
- OBSERVED: `AGENTS.md`
- OBSERVED: `doc/concepts/schema-driven-documents.adoc` (re-grounding 2026-12-24)
- HYPOTHESIS: `doc/requirements/general.adoc` (re-grounding 2026-12-24; if an outcome constant is added)
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/LinkFields.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/DocumentIndex.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/CatalogFieldCheckTest.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/DeadlinesTest.java`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/DueNotificationsTest.java`
- OBSERVED: `git-messaging-inbox/doc/`
- OBSERVED: `git-messaging-inbox/src/` (re-grounding 2026-12-24)

## Dependencies and Sequencing

- Depends on: PLAN-20
- Overlaps with: PLAN-24 (`git-forms`); never beside it. May run beside PLAN-31, which stays in `git-store` and `git-core`.

## Re-grounding at `79ad6a6e` (cleanup, 2026-12-24)

The orchestrator re-read this spec against `main` at `79ad6a6e` (after #211, #212, #218, #220, #224). Where the text above
differs from a point below, the point below applies.

1. Deliverable 1: the view a `SaveStep` gets on every attempt does show what the save changes: `tipBlobIds("")` against
   `blobIds("")`, `tipModes` against `modes` (`SaveStep.java:146-187`); `git-forms` compares them already
   (`TransitionGuards.java:327-328`). The restriction lies in `git-forms` alone. The library's own writes (counter, moves) are output of the step and
   not in the view.
2. Deliverable 1, paths the step does not see: `intermediate-save` writes the draft directly (`TransitionSave.java:87-88`), and
   the step does not run for a draft without changes. A finalize of a per-document kind merges the whole working branch, one of
   a numbered kind takes the entry's paths only (`DocumentFinalization.java:585-620`).
3. Deliverable 2: the entry is `DocumentEntry`, built by `DocumentEntries`. `keptFields` reads `document.yaml` only
   (:132, :151): a pointer into a split part must read the joined data. `met` already reads the joined data, by a top-level
   name (:178-183). `deadlineFields` is keyed by the name the workflow uses, so the record needs no change.
4. Deliverable 3: the limits are at `design.adoc` :2870-2876 and `usage.adoc` :1122-1124, :1128;
   `doc/concepts/schema-driven-documents.adoc` :236-240 also says "top-level date field".
5. See point 3 of the re-grounding at `7169aa74`.

## Re-grounding at `7f004e68` (cleanup, 2026-12-24)

After #226 (PLAN-10). `git-forms`, `git-directory`, `git-core` and the sources of `git-messaging` are unchanged since `79ad6a6e`, so
what this spec says of them held there; PLAN-29 (#225) is changing `git-forms` and is read again after its landing. Where the
text above differs from a point below, the point below applies.

1. `git-store` limits the writes of a per-key collection to its key already (`DocumentPaths.isWritable`, checked in
   `SaveAttempt`, `MALFORMED` with the fixed detail `edits: a path outside the readable key`). It is the pattern for the
   refusal of deliverable 1, which stays in `git-forms`.
2. `DueNotifications` of `git-messaging-inbox` reads the deadlines and their history itself (`DocumentHistory`, which compares the
   value of a deadline's `field`): deliverable 2 reaches it through `DocumentEntry.deadlineFields()`; test it there too.

## Re-grounding at `7169aa74` (cleanup, 2026-12-24)

After #225 (PLAN-29), which changed `git-forms`. `git-store`, `git-core` and the main sources of `git-messaging-inbox` are
unchanged since `7f004e68`. Where the text above differs from a point below, the point below applies.

1. Lines now: `LinkFields.collect` :82, `collectTags` :105; `SchemaChecks.checkCatalogs` :361; `DocumentIndex` asks `isStale()` at :231 and
   takes the view at :246; `Deadlines.entered` :203, `holdsState` :236; `DocumentEntries` `keptFields` :153, `met` :180. The
   limits of deliverable 1 are at `design.adoc` :2916-2921 and `usage.adoc` :1208-1210; those of deliverable 2 at `design.adoc` :1898,
   :1905, :1949, :1956, `usage.adoc` :567, :579, :582, :1216 and `schema-driven-documents.adoc` :243.
2. `CloneReader.startCommit` gives the commit a save counts the changes of a draft from (applied draft, else merge base): use it
   to name the files a draft changes, for `intermediate-save` and `Attachments` too.
3. `gdr-personal` on a deadline's `field` is refused at load, also behind a reference; `met-by` may be marked, because the index holds
   only whether it is set. Both rules hold for a field a pointer reaches: extend the check with the pointer. `SchemaFields` finds
   fields from the structure of a schema; reuse it to resolve a pointer where it fits.
4. The items of an array with `gdr-link`, `gdr-person` or `gdr-catalogs` are checked on the save, on the annotations of the
   validation as today; `SchemaFields` serves the search and is no replacement for them.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-30-call-paths-and-deadline-pointers.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
