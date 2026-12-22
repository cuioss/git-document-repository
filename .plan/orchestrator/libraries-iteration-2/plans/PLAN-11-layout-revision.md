# PLAN-11: Layout revision — attachments, parts, reserved keys, numbered entries as directories

epic: libraries-iteration-2
workstream: WS-05

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The operator revisited the stored layout of a document (2026-12-08) and chose all four revisions below. Before 1.0 the
stored format may break without migration (owner, 2026-12-08), so the layout changes in place. The ULID stays the directory name here; the
directory name for good (owner, 2026-12-08); PLAN-14 builds on deliverable 3.

Target layout (per-document kind, numbered kind alike):

```text
<collection>/<key>/
├── document.yaml          fields; workflow keys under one reserved key (deliverable 3)
├── parts/<property>.yaml  one per split part (gdr-split)
├── narrative/<name>.adoc  free-text fragments
├── files/<ulid>.<ext>     attached files, any type, bounded; name in document.yaml
└── report.adoc            generated output, never merged
<collection>/.counter      numbered kind only
```

## Deliverables

1. **Attachment slot `files/`.** An attachment is stored as `files/<ulid>.<ext>`; no user-chosen name appears in a
   path. Its display name, media type and size live in `document.yaml` under the reserved key, `gdr.files`
   (deliverable 3), so the name is content like every other field and never appears in a tree listing, a diff, the
   listing tool or a log. The display name is at most 255 characters without control characters, otherwise free text;
   `<ext>` is the display name's last extension, lower-cased, if it matches `[a-z0-9]{1,10}`, else the file is
   `files/<ulid>` (owner, 2026-12-08, third grilling, Q8); a violation is `INVALID` naming the argument.
   `DocumentLayout` gives the path from the ULID and the extension. The bytes go through PLAN-21's binary content
   service: `Binaries.upload(InputStream, length)` gives a `BinaryRef`, the save writes it with `TreeEdit.PutBlob`, a
   read returns a `BinaryContent`; nothing holds an attachment in memory. The size limit is PLAN-21's
   `store.binaries.max-size` (default 16 MiB), which a kind may lower in `kinds.yaml` (`attachments.max-size`) but
   never raise, checked before reading. An attachment is never transformed (it is evidence) and never merged by
   content: a concurrent change of the same file is a conflict. Erasure: a removed attachment stays in history; state
   it in `doc/concepts/data-protection.adoc`. (Decided by the owner, 2026-12-08, second grilling, Q6, Q14, Q17, Q18;
   supersedes the first draft's user-chosen file name with path rules and `ExplicitSave.BLOB_LIMIT` as the limit.)
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. **Split parts under `parts/`.** `<key>/parts/<property>.yaml`; the refusal of a split property named `document`
   goes, since the namespaces no longer meet. `StateMerge`, `Stages`, `StageChecks`, `DraftStaging` follow.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Workflow keys out of the schema's namespace.** Today `state` (document) and `completion` (stage part) are written
   into user data. Decided (owner, 2026-12-08): they move under one reserved key,
   `gdr: {state, completion}` (PLAN-14 adds `kind`), and a schema property named `gdr` (of the document or a split
   part) is `MALFORMED` at load: one reserved name instead of a growing list.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Numbered entry as a directory.** `<collection>/<number>/` with the same inside as a per-document directory
   (`document.yaml`, `parts/`, `narrative/`, `files/`, `report.adoc`); the draft before the first save lives at
   `<collection>/<ulid>/` and is moved to `<collection>/<number>/` in the commit that allocates the number.
   `DocumentPaths` of `git-store` already owns every file below `<collection>/<id>/`. The file form
   `<collection>/<id>.<suffix>` stays: the person entries of `git-directory` are `persons/<pseudonym>.yaml` in the
   `MAIN` collection `persons` (`PersonSave`), which `StoreIndex` reads through `DocumentPaths` (re-grounded at
   `a6d44c3`, cleanup 2026-12-08). Release of a numbered entry takes the directory.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Decision and documentation.** Amend ADR-0008 (or supersede it with the next number) with the four changes and
   their reasons; GDR-FORMS-3 and its design section; `git-forms/README.adoc` diagram of the directory (replaces the one
   PLAN-01 deliverable 6 drew); usage and extending guides.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
6. A failed document is retried when its source moves, and its skip is seen (PLAN-17 landing L3-2 and L1-3, 2026-12-16): `StoreIndex.contributeRecorded` skips a document recorded as failed while its blob ids are unchanged, whatever new commits its source gets, and says nothing; a new commit of the source retries the document once, and a skipped one is logged
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer

## Inbound from PLAN-01's landing (2026-12-16, handle-open item 10)

- **The ULID sentence.** PLAN-01's landing asked that the layout documents state why the document directory is named by
  the ULID. The documentation step of this plan (the `git-store` and `git-forms` layout text it rewrites) states it in
  one sentence; the reason is read from ADR-0003 and the layout concept before building on it, not from this note. Not a deliverable.

## Inbound from PLAN-17's landing, the lock-order lead (2026-12-16, handle-open)

- `ListenerDispatch.java:496` takes a subscription lock blocking inside `StoreEvents.emit`, while a listener holding it may
  wait for the index lock, and a contributor that fetches holds the index lock and emits (landings/PLAN-17.md L3-3, read
  by the orchestrator: the lines hold, the cycle is not shown). Deliverable 6 edits `StoreIndex`: when its test setup can
  run the two orders against each other with a timeout, add that test and report the result either way; do not change
  the locking without a shown cycle. Not a deliverable.

## Inbound from PLAN-21's landing (2026-12-17)

PLAN-21 shipped as PR #166 (`e5e2b92c`) and unblocks this plan. A kind's attachment limit (`attachments.max-size`) lowers
`store.binaries.max-size` through the `lowerLimit` of `writer.binaries().upload(...)`; it never raises it. Save and
finalize copy a document file by blob id and read none of it, so a file above 16 MiB can now be saved and finalized, but
`StoreIndex.contents` (`StoreIndex.java:801`) and `git-forms`' `CloneReader` (`:413`) still read every file whole at 16 MiB:
a document whose source is above that is unreadable to the index, and deliverable 6 of this plan (a recorded failed
document is retried on a new commit) meets it. `SaveStep.Edits` gained the component `binaries`
(`SaveStep.java:210`); `git-forms` `DraftStaging` and `UnchangedSave` were adapted. No file surface is added.

## Standing Constraints

- **Names since PLAN-22 (2026-12-11, `main` at `f1f090e`):** the `git-core` types naming a commit or a tree carry the
  prefix `Git`. Where this spec says `TreeEdit`, read `GitTreeEdit` (likewise `GitCommitMetadata`, `GitCommitSigning`,
  `GitTreeOperation`); lines cited at an older base have moved.

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine.
- **Owner decisions are applied, not re-asked:** the size limit (1) and the form of (3) were decided on
  2026-12-08; requirements change only on the owner's word.
- **Conventions of `AGENTS.md`:** results instead of exceptions for expected outcomes, `CuiLogger` with the module's
  `LogRecord` holder, JUnit 5, `cui-test-generator`, EasyMock (HO-12), Javadoc on every public type and method.
- **No test verifies a document** (owner, 2026-12-04). Design and guides follow the code in the same deliverable,
  written to the rules of PLAN-01 (`doc/README.adoc` style section). `AGENTS.md`: only the `git-forms` and `git-store`
  paragraphs of "Current state".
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
- A test per deliverable 1 to 4 fails on the old layout and passes on the new one.
- ADR-0008 (or its successor) records the owner's answers to (1) and (3).
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19). The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`; A test shows that a document whose contributor threw is called again once its source has a new commit that leaves the document's blob ids as they were, and that a contributor which throws again records the document again at the cost of one operation, as before (at 491e90ec `contributeRecorded`, StoreIndex.java 765-770, returns the previous entry while the blob ids equal the record); a test shows that a refresh which skips a recorded document logs one WARN naming the alias, the source and the document key, and no other message names a skipped document; the Javadoc of IndexContributor and the failure-analysis section of git-store/doc/design.adoc state when a failed document is retried. No catch of a broad type is added, and the freeze of k operations for k new failing documents is unchanged (owner 2026-12-14: isolation is per document).

## Claim Labels

- OBSERVED: the layout, the `document` refusal, `state` and `completion` in user data, the numbered entry file and its
  rename from `<ulid>.yaml` are described in `git-forms/doc/design.adoc` § GDR-FORMS-3, GDR-FORMS-5 (stages) and
  GDR-FORMS-9 at `e7dfc32`; `DocumentPaths` in `git-store/doc/design.adoc` at `e7dfc32`.
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: git-store/doc/design.adoc still holds DocumentPaths (design.adoc:301, :2808); the other documents it names are untouched. Earlier evidence: GDR-FORMS-3 layout 574-614, state top-level (TransitionStep.java:106), completion in stage part (Stages.java:55), DocumentPaths in git-store design 284; all present at 491e90ec
- HYPOTHESIS: no caller outside the numbered entry needs the file form `<collection>/<id>.<suffix>`.
  - verdict: contradicted | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: re-grounded at 0e1620d9: PersonSave.java:62-63 and :669 still store persons/<pseudonym>.yaml in the main collection (PERSONS at :103), and :620 adds the image file persons/<pseudonym>.<format> beside it. Earlier evidence: PersonSave.java:89-92,420,480 stores persons/<pseudonym>.yaml in the main collection, DocumentPaths.java:35-40 supports the file form; deliverable 4 keeps it

## Expected Surface

- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-store/src/test/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-forms/doc/`
- HYPOTHESIS: `git-forms/README.adoc`
- HYPOTHESIS: `git-store/doc/`
- HYPOTHESIS: `doc/adr/`
- HYPOTHESIS: `doc/requirements/git-forms.adoc`
- HYPOTHESIS: `doc/concepts/data-protection.adoc`
- HYPOTHESIS: `AGENTS.md`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/StoreIndexTest.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/IndexContributor.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`

## Dependencies and Sequencing

- Depends on: PLAN-17, PLAN-21, PLAN-27
- Attachments are uploaded and read through PLAN-21 (decided (owner, 2026-12-08, Q19)).
- The callback failure policy lands before the feature chain; PLAN-17 itself runs after PLAN-04 and PLAN-06
  (decided (owner, 2026-12-08)).
- PLAN-14 waits for it. PLAN-07 no longer does: its image is not a `files/` attachment.

## Hand-Off Command

```text
claude --model claude-fable-5-2 --effort high "/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-11-layout-revision.md effort=high"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
