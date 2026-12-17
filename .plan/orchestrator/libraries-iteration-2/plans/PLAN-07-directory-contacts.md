# PLAN-07: Contact attributes, profile image and unique initials of a person

epic: libraries-iteration-2
workstream: WS-03

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The owner (2026-12-07): "We need attributes for communication (intern, email, phone, ...). The types should be
modelled using a catalogue. The data-structure is to be shown visually (diagram) at the module's README."

Today a person entry (`persons/<pseudonym>.yaml`, `doc/concepts/directory-and-catalogs.adoc` 94-106) holds
`subject-hash`, `name`, `memberships`, `since`, `confirmed`; `PersonEntry.Member` (`git-store`) exposes `pseudonym`,
`name`, `memberships`. Catalogs (`catalog/`) hold roles and teams and application catalogs, read by `Catalogs`.

Result: a catalog of communication types (ids such as `internal`, `email`, `phone`; each with a display name and a
value format) and a list of contacts on a person entry, each naming a type of that catalog and a value. The messaging
modules (PLAN-09) map these type ids to channels and read a recipient's address through the read side of the
directory.

**Added by the owner (2026-12-07):** "We need some kind of gravatar or similar. Actually a storage of user provided
images, and if not there we need the name based variant. Although this should be implemented in the UI, the directory
must provide unique 2-3 letter combinations. The visuals how to display will stay in the UI." So the directory stores
an optional image per person and assigns every person unique initials of 2 or 3 letters; it renders nothing.

## Deliverables

1. **Model and catalog.** The communication-type catalog (file, schema, the built-in defaults if any) and the
   `contacts` list of a person entry; validation of a contact against its type's format; the `PersonEntry` read side
   exposes contacts so `git-messaging` can read an address through the `PersonDirectory` interface without depending on
   `git-directory`.
   **Decided (owner, 2026-12-08):** the catalog is `catalog/communication-types.yaml` in the directory repository,
   edited by the application like any other catalog and checked by PLAN-06's catalog check; the library ships no
   built-in types, only a documented example (`email`, `phone`, `mobile`); `internal` is not a contact value, every
   person is reachable internally by pseudonym; a person may hold several contacts of one type, at most one
   `preferred: true` per type; contacts are readable through the `PersonDirectory` read side, and the periodic
   confirmation (GDR-DIR-5) covers them.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core
   - Persona: implementer
2. **Writes and erasure.** The attested writes of `GitPersonDirectory` (create, save, prefilled entries, confirmation)
   accept contacts; an erasure removes them from the current record; the catalog check of PLAN-06 (HO-15) covers the new
   catalog (a type in use is retired, never deleted).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **Documentation.** Requirement(s) in `doc/requirements/git-directory.adoc` (next free GDR-DIR number), the concept
   sections (`directory-and-catalogs.adoc`, `data-protection.adoc`), the design and guides, and **a diagram of the data
   structure in `git-directory/README.adoc`**: person entry, memberships, contacts, profile image, initials, the catalogs they reference
   (block type, `pm-documents:ref-svg-diagrams`).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
4. **Profile image of a person.** The directory stores an image the user provides (upload through an attested write of GitPersonDirectory, read through the PersonEntry read side, removed by erasure and replaceable). **Decided (owner, 2026-12-08):** formats PNG, JPEG and WebP, never SVG (it can carry script); at most 256 KiB;
   dimensions read from the header; no re-encoding and no image library, but metadata removed losslessly in own
   code before storing (JPEG APPn segments, PNG ancillary text and `eXIf` chunks, WebP `EXIF` and `XMP` chunks), so
   no location or camera data is stored. It lives beside the entry as `persons/<pseudonym>.<ext>`, versioned and
   signed like the entry; a person is not a `git-forms` document directory, so PLAN-11's `files/` slot does not
   apply. An erased image stays in the Git history; the data-protection concept states it, as it does for erased
   entries. How the UI renders it, crops it or falls back is NOT this module's concern.
   **Decided (owner, 2026-12-08, second grilling, Q5, Q14, Q18):** the image never sits in the in-memory index: the
   person entry carries `image: {format, id}` or nothing, and the lookup `image(pseudonym)` returns the bytes as a
   `BinaryContent` of PLAN-21 (`stream()`, `transferTo(OutputStream)`, `size()`, `id()`), read bounded from the tip.
   The upload goes through PLAN-21's `Binaries.upload` and `TreeEdit.PutBlob`; the metadata stripping is a transform
   held in memory, allowed because the 256 KiB image is within PLAN-21's 1 MiB transform bound.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **Unique initials of a person.** When no image exists the UI shows a name-based variant; the directory provides for every person a unique combination of 2 or 3 letters derived from the name (proposed: first letters of the first and last name part, then a third letter on a collision; a deterministic rule with a defined fallback for names without letters or with diacritics). Assigned once and stored in the entry, so a person's initials never change when another person joins; unique among current members; read through the PersonEntry read side. **Decided (owner, 2026-12-08):** stored in the entry at creation; unique among current members and freed on
   erasure; a user may change them through an attested save, refused when taken; alphabet ASCII A-Z after
   removing diacritics (Unicode NFD); a name without letters takes its initials from its pseudonym. Colours, shapes and rendering stay in the UI.
   **Decided (owner, 2026-12-08, second grilling, Q4):** the candidates, in order: (1) first letter of the first and
   of the last name part; (2) first letter, a middle letter of the name, last letter; (3) the first free combination
   starting with the first letter, in A-Z order; (4) any free combination. When every combination of a length is
   taken, the length grows: 2, 3, then 4, 5, 6 letters, by the same rules; a create is never refused for want of
   initials. Prefilled (unbound) entries get initials at creation and keep them when bound.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. An unbound pair is refused until it has an entry (PLAN-03's question on `pseudonym()`, decided by the operator on 2026-12-16): the pseudonym a first `login` holds in memory is no longer answered to a write of any thread; `pseudonym()` of a pair without an entry is refused, and only the bind's own save keeps its thread-bound hold; and `pseudonym`, `login`, `bind` and `create` refuse in one order (PLAN-01's question 3, decided by the operator on 2026-12-16): an unavailable directory first, then malformed input, then state (at 491e90ec `create` checks the entered name and memberships and the pair before the directory is read)
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer

**Owner decisions (2026-12-08):** every question this spec raised is decided and written into deliverables 1, 4
and 5 above.

## Inbound from PLAN-06's landing (2026-12-14)

PLAN-06 shipped as `1518243b`: `PersonDirectory` is read-only, `Catalogs.saveStep()` returns `CatalogCheck`, and
`PersonSave`, `PersonYaml`, `MainTip` and `CatalogSnapshot` were rewritten. Re-read them at `main`. Two minors stay open
for the next plan that edits `git-directory` (landings/PLAN-06.md m4, m5; not deliverables of this plan, take them if
the files are touched anyway): `PersonYaml.holdsNoContent` skips a leading byte order mark while `isBlockSequence` and
`withoutEmptyFlowSequence` do not, so a BOM-prefixed `erasures.yaml` lets `create` pass and refuses `erase`; and
`CatalogCheckTest` has no save-level test for a self-parent, a cycle through a deleted parent, or a save that repairs an
already-unreadable catalog.

## Inbound from the descriptor-contracts finding (2026-12-14)

`inbox/data-contracts-ingestion-2026-12-14-001.md` (operator, read at `ea18209`; line numbers there have moved) proposes one contract rule for the descriptors. A lead from a read-only analysis, spot-checked by the orchestrator (the unknown-key divergences in `git-forms`, `git-directory` and `git-store` hold). Not a deliverable of this plan unless the plan has room; the owner decides.

- **D9**: PLAN-06 shipped `Catalogs.saveStep()`; expose the same check as a CI main so catalog commits made outside the library are checked too (this plan relies on it).

## Inbound from PLAN-01's landing (2026-12-16, handle-open item 10)

- **`GitPersonDirectory.java:98` (L3-1, minor).** The class Javadoc says a refused or failed save leaves the draft until
  the draft expiry; the design says no draft exists before `saveDraft` and the store schedules no expiry. Deliverable 6
  edits this file: correct the sentence there, and re-read it at `491e90ec` first (not re-read by the landing).
- **`create` on a pseudonym collision keeps the held pseudonym and answers `NOT_BINDABLE` (kept, owner question 2).**
  Deliverable 6 does not change it: the hold lasts until an entry binds the pair, and writes stay refused meanwhile.

## Inbound from PLAN-21's landing (2026-12-17)

PLAN-21 shipped as PR #166 (`e5e2b92c`) and unblocks this plan. What it changed here: `GitTreeEdit` gained `PutBlob`, so the
exhaustive `switch` of `PersonSave` (`PersonSave.java:456`) refuses it; `CatalogCheck`'s Javadoc was reworded. The image
of a person (the use of the `256 KiB` limit in the spec of PLAN-21) takes `writer.binaries()` of `git-store`:
`upload(stream, length, lowerLimit, check)` with a `BinaryCheck` for format and size, and `store.binaries.max-size` as the
ceiling a use may lower and never raise. `StoreIndex` and the person index read every file whole at 16 MiB; with the
ceiling raised above that an uploaded image makes its document unreadable (landings/PLAN-21.md L1-1, ADR 0015:184-187):
a use here keeps its limit at or below 16 MiB.

## Standing Constraints

- **Names since PLAN-22 (2026-12-11, `main` at `f1f090e`):** the `git-core` types naming a commit or a tree carry the
  prefix `Git`. Where this spec says `TreeEdit`, read `GitTreeEdit` (likewise `GitCommitMetadata`, `GitCommitSigning`,
  `GitTreeOperation`); lines cited at an older base have moved.

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only specific
  expected exceptions, document what propagates, and state on every SPI what an implementation may throw.
- **Conventions of `AGENTS.md`:** JPMS `module-info.java`, JSpecify `@NullMarked`, results instead of exceptions for
  expected outcomes, `CuiLogger` with a `LogRecord` holder and its holder test (unique ids in level range), JUnit 5,
  `cui-test-generator`, EasyMock (approved for every module, HO-12), `DomainTermAbsenceTest`, Javadoc on every public
  type and method, license headers via `-Ppre-commit`.
- **Owner decisions are applied, not re-asked:** the decisions of 2026-12-08 (in this spec and in
  PLAN-08) are recorded in the design document; a question no spec settles goes to the owner through the
  question tool.
- **Documentation:** requirement in `doc/requirements/`, design in `<module>/doc/design.adoc`, `usage.adoc`,
  `extending.adoc`, `README.adoc` with a diagram (load `pm-documents:ref-svg-diagrams`), written to the rules of
  PLAN-01 (`doc/README.adoc` style section). No test verifies a document (owner, 2026-12-04).
- **Data protection (GDR-NFR-3, `doc/concepts/data-protection.adoc`):** personal data never appear in a commit
  message, trailer, log line or exception message; an erasure removes it from the current record.
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands
  in `CLAUDE.md`. `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one. The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- `git-directory/README.adoc` shows the data structure as a diagram.
- An erasure test shows the contacts gone from the current record.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- An image is stored, read, replaced and removed by erasure through tests; a refused format, an oversized file and a forged
  header are results, not exceptions.
- A test creates persons with colliding names and shows every current member has distinct initials (2 letters first, growing up to 6 when a length is used up) that do not change when later persons are added; a test exhausts the 2-letter combinations of one first letter and shows the fallback order.
- No image byte is held by the person index (test: the entry carries only `{format, id}`); A test shows that, for a pair whose `login` answered `ENTRY_REQUIRED` and that has no entry, `pseudonym` answers a refusal on every thread, including a thread other than the one that logged in, and that a write by that pair through the writer is refused for that reason (at 491e90ec `GitPersonDirectory.java` 758-766 answers `heldInMemory.get(subjectHash)` to every thread); a test shows that `create` and `bind` of the pair still save under their own pseudonym and that the pair's next write after the save is authored under the entry's pseudonym; a test shows that a pair bound to a prefilled entry never has a write authored under a pseudonym that names no entry; GDR-DIR-3 states the refusal, and the usage guide tells an application to `create` or `bind` before the first write a test per call shows the one refusal order for a stale directory with a malformed input: `UNAVAILABLE` from `pseudonym`, `login`, `bind` and `create` alike, and the usage guide states it; (requirement text on the owner's word given on 2026-12-16).

## Expected Surface

- HYPOTHESIS: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-directory/README.adoc`
- HYPOTHESIS: `git-directory/doc/`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/PersonEntry.java`
- HYPOTHESIS: `doc/requirements/git-directory.adoc`
- HYPOTHESIS: `doc/concepts/directory-and-catalogs.adoc`
- HYPOTHESIS: `doc/concepts/data-protection.adoc`
- HYPOTHESIS: `doc/resources/diagrams/`
- OBSERVED: `AGENTS.md`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/GitPersonDirectory.java`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/GitPersonDirectoryTest.java`
- OBSERVED: `git-directory/doc/design.adoc`
- OBSERVED: `git-directory/doc/usage.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-06, PLAN-17, PLAN-21
- The image is stored and read through PLAN-21's binary content service (decided (owner, 2026-12-08, Q19)).
- Both change `GitPersonDirectory` (decided (owner, 2026-12-08)). May run beside PLAN-11.
- The profile image does not use PLAN-11's `files/` slot (decided (owner, 2026-12-08)): a person is not a `git-forms`
  document directory.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-07-directory-contacts.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
