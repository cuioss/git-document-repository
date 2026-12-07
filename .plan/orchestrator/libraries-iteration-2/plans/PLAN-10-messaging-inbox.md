# PLAN-10: Module `git-messaging-inbox` — the application-local channel

epic: libraries-iteration-2
workstream: WS-04

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Build the application-local channel PLAN-08 specified: the `internal` communication type delivered into a recipient's
inbox, with the life cycle (open, done and what PLAN-08 decided), listing, marking done, the fully qualified link to the
document to edit, and the tasks that `git-forms` workflows produce.

## Deliverables

1. **Module skeleton.** `git-messaging-inbox/` as PLAN-09's deliverable 1, with its edges (`git-messaging`, `git-forms`
   per PLAN-08), registered as the channel of type `internal`.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
2. **Inbox store and life cycle.** Persistence as PLAN-08 decided (in Git: through `StoreWriter` with signed commits and
   attestation; or the SPI), the state transitions, concurrency (two devices marking done), and the read side
   (open items of a recipient, history).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Workflow tasks.** The `git-forms` events PLAN-08 chose produce inbox entries with the document link; the closing
   rule PLAN-08 chose.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documentation.** `README.adoc` with the inbox life-cycle diagram (state type), design, usage, extending;
   `AGENTS.md` paragraph.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter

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
- Every GDR-INBOX requirement has a design section and a test.
- The module README shows the inbox life cycle as a diagram.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Expected Surface

- HYPOTHESIS: `git-messaging-inbox/`
- OBSERVED: `pom.xml`
- OBSERVED: `AGENTS.md`
- HYPOTHESIS: `doc/requirements/git-messaging-inbox.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-09, PLAN-04

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-10-messaging-inbox.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
