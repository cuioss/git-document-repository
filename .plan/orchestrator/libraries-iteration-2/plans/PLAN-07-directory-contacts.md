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
4. **Profile image of a person.** The directory stores an image the user provides (upload through an attested write of GitPersonDirectory, read through the PersonEntry read side, removed by erasure and replaceable). Bounded and checked before it is stored: allowed formats (proposed PNG, JPEG, WebP; never SVG, which can carry script), a size limit (proposed 256 KiB) and dimensions read from the header; no re-encoding unless the owner approves an image library (re-encoding would also strip EXIF metadata, a privacy concern to put to the owner). Where it lives: a file beside the entry in the persons repository (proposed persons/<pseudonym>.<ext>), so it is versioned and signed like the entry; a git history keeps an erased image, which the data-protection concept must state. How the UI renders it, crops it or falls back is NOT this module's concern.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **Unique initials of a person.** When no image exists the UI shows a name-based variant; the directory provides for every person a unique combination of 2 or 3 letters derived from the name (proposed: first letters of the first and last name part, then a third letter on a collision; a deterministic rule with a defined fallback for names without letters or with diacritics). Assigned once and stored in the entry, so a person's initials never change when another person joins; unique among current members; read through the PersonEntry read side. Owner questions at refine: stored versus computed on read, whether a former member's initials are freed, whether the user may choose them, and the alphabet (ASCII letters only, or letters of the name as written). Colours, shapes and rendering stay in the UI.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

**Open questions for the owner (ask at refine):**
- Which types ship as defaults (internal, email, phone, mobile, teams, ...) and is the catalog editable by the
  application like any other catalog?
- Is `internal` a contact value at all, or implied for every person (the local inbox of PLAN-10 addresses a pseudonym)?
- Several values per type (two e-mail addresses), and a preferred one?
- Contacts are personal data: may an application read them through the `PersonDirectory` interface (needed by
  messaging), and does the confirmation (GDR-DIR-5) cover them?
- Image: formats, size limit, whether an image library may re-encode (dependency approval; strips EXIF), and whether an
  erased image may stay in the history (it does today for every erased entry, see `data-protection.adoc`).
- Initials: stored or computed, freed after a person leaves, chosen by the user, and the alphabet.

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only specific
  expected exceptions, document what propagates, and state on every SPI what an implementation may throw.
- **Conventions of `AGENTS.md`:** JPMS `module-info.java`, JSpecify `@NullMarked`, results instead of exceptions for
  expected outcomes, `CuiLogger` with a `LogRecord` holder and its holder test (unique ids in level range), JUnit 5,
  `cui-test-generator`, EasyMock (approved for every module, HO-12), `DomainTermAbsenceTest`, Javadoc on every public
  type and method, license headers via `-Ppre-commit`.
- **Owner decisions are asked, not taken:** every open question below is put to the owner through the question tool at
  refine or outline; the answer is recorded in the design document.
- **Documentation:** requirement in `doc/requirements/`, design in `<module>/doc/design.adoc`, `usage.adoc`,
  `extending.adoc`, `README.adoc` with a diagram (load `pm-documents:ref-svg-diagrams`), written to the rules of
  PLAN-01 (`doc/README.adoc` style section). No test verifies a document (owner, 2026-12-04).
- **Data protection (GDR-NFR-3, `doc/concepts/data-protection.adoc`):** personal data never appear in a commit
  message, trailer, log line or exception message; an erasure removes it from the current record.
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands
  in `CLAUDE.md`. `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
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
- A test creates persons with colliding names and shows every current member has distinct 2-3 letter initials that do not change when later persons are added.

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

## Dependencies and Sequencing

- Depends on: PLAN-06, PLAN-11
- The profile image (deliverable 4) uses the attachment slot `files/` of PLAN-11 (operator, 2026-12-08) instead of
  the ad-hoc `persons/<pseudonym>.<ext>`; the persons' collection stays pseudonymous.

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
