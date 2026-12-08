# PLAN-08: Messaging — concept, decisions, requirements and module structure

epic: libraries-iteration-2
workstream: WS-04

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The owner (2026-12-07): "The messaging is to be implemented threefold: a module for the data-structure and api; one
implementation for application-local messages (your tasks) with inbox, done and other related aspects for workflows. A
message should always provide a fully qualified link to the document to edit. In addition the api should be extensible
(spi) so the main application can implement stuff like email, teams, ... So a call could be
`send(MessageBody body, COMMUNICATION.INTERNAL or EMAIL or TEAMS)` (varargs); there is then a mapping with the catalogue
types and implementation." The owner chose **two modules** (2026-12-07): `git-messaging` (model, API, SPI, mapping) and
`git-messaging-inbox` (the local implementation).

CLAUDE.md requires a plan before adding a module, with the order and open decisions in
`doc/concepts/module-structure.adoc` and the decisions in `doc/adr/`. This plan writes that: no code.

## Deliverables

1. **Concept** `doc/concepts/messaging.adoc` (engineering-narrative style): what a message is (recipients as
   pseudonyms, body, the document link, the communication types), how `send` maps catalog types to channel
   implementations, the local inbox and its life cycle (open, done, ...), how workflow transitions and deadlines of
   `git-forms` produce tasks, data protection of message content, and a diagram of each (flow of a `send`; inbox life
   cycle as a state diagram).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-narrative-styles, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
2. **Decisions and module structure.** An ADR (next free number) recording the decisions below; `module-structure.adoc`
   and the module table and graph in `AGENTS.md` and `doc/README.adoc` extended by the two modules and their edges
   (proposed: `git-messaging` → `git-store`; `git-messaging-inbox` → `git-messaging` and `git-forms`).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
3. **Requirements** `doc/requirements/git-messaging.adoc` (GDR-MSG-n) and `doc/requirements/git-messaging-inbox.adoc`
   (GDR-INBOX-n), "must" statements only, numbered from 1.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

**Decisions of the owner (2026-12-08), recorded by the ADR and cited by the requirements:**
- **Communication types:** open ids from the catalog of PLAN-07 (`CommunicationType.of("teams")`) plus constants
  for the types every application has, `INTERNAL` and `EMAIL`, so a call reads `send(..., INTERNAL, EMAIL)`.
- **Sender:** `send(sender, attestation, body, types...)`. The sender is `(authority, subject)`, resolved to its
  pseudonym through the `PersonDirectory` as every save is (PLAN-03); delivery to `internal` is a signed, attested
  save; external channels receive the sender's pseudonym only.
- **The link:** from the configuration map, `messaging.link-template` (for example
  `https://app.example/{alias}/{kind}/{id}`), filled from the typed link `<alias>:<kind>/<id>`; a `send` without a
  document link, or a template missing at open, is `MALFORMED`.
- **Where the local inbox lives:** in Git, no storage SPI. An inbox repository; every message its own document keyed
  by a ULID with the recipient's pseudonym as a field, so senders never contend on one reference; "my open items"
  from the in-memory index; marking done is a signed, attested save.
- **Retention and erasure:** a message marked done leaves the current record after `messaging.inbox.retention`
  (default `P90D`), like draft expiry; erasing a person removes their messages from the current record; the history
  keeps them, stated in `data-protection.adoc`.
- **Delivery semantics:** one outcome per type and recipient; no retry in the library; no fallback from a failed
  external channel to `internal` (the application decides from the result).
- **Tasks from workflows:** computed, never stored, like `Deadlines`. A state may declare `notify: <team>/<role>`
  (a key of PLAN-15's format); a document in such a state is a task of every holder of that role
  (`PersonDirectory.find(PersonQuery)`, which replaces `holders` under PLAN-18's read-access ADR); leaving the state ends it, and no user marks it done. A due deadline sends a message,
  not a task; a stage creates nothing.
- **Release requests by agents** (Audit-Notary UC-DOC-8, `doc/use-cases/02-documents.adoc:354-403`): a message to
  the holders of the role the workflow names (`notify: <team>/<role>`), with the document link and the requester's
  comment. Rights stay opaque (PLAN-15): the library cannot list the holders of a right, only of a role.
- **Assignment of a document or task to a person:** deferred. The concept records it as an open question with the
  proposal (a typed-link field plus an inbox task); nothing is built.

## Standing Constraints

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
  in `CLAUDE.md`. `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- Every decision above is recorded in the ADR; the requirements cite it.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Expected Surface

- OBSERVED: `doc/concepts/module-structure.adoc`
- HYPOTHESIS: `doc/concepts/messaging.adoc`
- HYPOTHESIS: `doc/adr/`
- HYPOTHESIS: `doc/requirements/git-messaging.adoc`
- HYPOTHESIS: `doc/requirements/git-messaging-inbox.adoc`
- HYPOTHESIS: `doc/resources/diagrams/`
- OBSERVED: `doc/README.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-01

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-08-messaging-concept.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
