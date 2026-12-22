# PLAN-09: Module `git-messaging` — model, `send` API, channel SPI, type mapping

epic: libraries-iteration-2
workstream: WS-04

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Build the module PLAN-08 specified: the message model, the API `send(body, types...)`, the channel SPI an application
implements (e-mail, Teams, ...), and the mapping from catalog communication types (PLAN-07) to channel
implementations. Every message carries the fully qualified link PLAN-08 decided.

## Deliverables

1. **Module skeleton.** `git-messaging/` with `pom.xml` (automatic module name `de.cuioss.git.document.messaging`),
   `module-info.java`, the `module-layering` edge(s) PLAN-08 decided, the root `<modules>` entry,
   `DomainTermAbsenceTest`, the native-image decision (metadata or none, with the reason), `LogRecord` holder and its test.
   - Skills: pm-dev-java:java-core, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
2. **Model and API.** Message, body, recipients (pseudonyms), communication type, the document link; the facade
   `send(sender, attestation, body, types...)` (PLAN-08's decisions: `CommunicationType` ids with the constants
   `INTERNAL` and `EMAIL`, the link from `messaging.link-template`) and its per-type, per-recipient result, with no
   retry and no fallback; outcomes as a closed list with a result type like the
   other modules.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core
   - Persona: implementer
3. **SPI and mapping.** The channel interface (its contract states what an implementation may throw and what `send`
   does with it — no broad catch), registration through `ServiceLoader` and as candidate instances (the
   `StoreProviders.select` pattern), the mapping of catalog type ids to channels, and the address lookup through the
   `PersonDirectory` read side (contacts of PLAN-07).
   **Decided (owner, 2026-12-08, second grilling, Q22, Q26-Q29):** the address is the `preferred` contact of the type,
   else the first in entry order; without one, the fallback chain `messaging.fallback` (default any type → `EMAIL` →
   `INTERNAL`, empty turns it off) applies, never after a failed delivery; at most one delivery per recipient and
   channel; the outcomes `DELIVERED_BY_FALLBACK` (requested and used type) and `NO_ADDRESS`. The body is a subject
   and plain text, at most 64 KiB, `MALFORMED` above (Q23).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documentation.** `README.adoc` with a diagram (model and channels), `doc/design.adoc` per GDR-MSG-n,
   `usage.adoc` (wire, map, send), `extending.adoc` (write a channel); `AGENTS.md` paragraph for the module.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter

## Inbound from PLAN-08's landing (2026-12-11)

Read ADR-0014 and `doc/requirements/git-messaging.adoc` as they are on `main`; where this spec says otherwise (the
call has a recipients argument, D3; the fallback applies although deliverable 2 says "no fallback"), they win. Settle
with the owner through the question tool, and write into the ADR and requirements, before the code:

- how the SPI hands the sender's attestation to the inbox, and whether an external channel receives it;
- the typed link: `git-messaging` depends on `git-store` only, `TypedLink` is a `git-forms` type;
- the closed outcome list (GDR-GEN-3), and which outcomes count as success;
- the outcome of a requested type whose fallback is dropped, and of two types on one channel;
- which outcome `PersonDirectory` gives for an unknown pseudonym (Javadoc and git-store requirement).

## Standing Constraints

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
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- Every GDR-MSG requirement has a design section and a test.
- Tests: a recipient without the requested type reached by fallback, a fallback onto an already requested channel
  dropped and reported, a failed channel not falling back, an empty `messaging.fallback` turning it off.
- The module README shows the model as a diagram.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Expected Surface

- HYPOTHESIS: `git-messaging/`
- OBSERVED: `pom.xml`
- OBSERVED: `AGENTS.md`
- HYPOTHESIS: `doc/requirements/git-messaging.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-08, PLAN-07, PLAN-03, PLAN-27

## Hand-Off Command

```text
claude --model claude-fable-5-2 --effort high "/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-09-messaging-module.md effort=high"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
