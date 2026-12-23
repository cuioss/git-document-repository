# PLAN-16: Workflow integrity — frozen states, reopen on save, reviewed revision, four-eyes, deadline rules

epic: libraries-iteration-2
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The UI-defined workflow features that must hold for every writer and be verifiable from the repository alone, so they
live in the library (WS-06 rule, operator 2026-12-08). Sources in Audit-Notary at `f40fd89`:
`doc/specification/rest-api.adoc` (reopen by save 1329-1335; frozen once-released types in `doc/specification/category-samm.adoc:73-87`
and incidents 3380-3386; deadline rules 4026-4060; release of the reviewed revision 6351-6353) and
`doc/use-cases/02-documents.adoc:443-460` (`change-reviewed-revision`, `change-frozen-at-write`).

## Deliverables

1. **Frozen final state.** A state may be marked `frozen: true`: once a document has been finalized into a frozen state, every
   save, draft save and transition is refused at write time with a new outcome `DOCUMENT_FROZEN` (name decided (owner, 2026-12-08); Audit-Notary maps it to its
   `DOCUMENT_RELEASED`), checked per attempt against the tip, so a concurrent writer cannot slip past.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **Reopen on save.** A workflow option `reopen-on-save: <state>` (proposal for the UI's types: `draft`): the first
   save of a finalized, non-frozen document moves it to that state in the same commit, carrying
   `Transition: gdr-reopen` (PLAN-15 deliverable 4; the `gdr-` prefix is reserved, owner 2026-12-08, Q8); the next finalize gives version `n+1` (third grilling, Q4). Replaces the need for an explicit
   `revise` transition where the workflow wants it; the explicit form stays valid.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Release of the reviewed revision.** A release transition takes the commit id the reviewer saw and passes it to
   `StoreWriter.release`, which already supports a pinned release; a tip that moved on is a new outcome
   `CHANGED_SINCE_REVIEW` naming no data. The resume logic of `DocumentTransitions` (incomplete release) stays correct
   for a pinned call.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Four-eyes, opt-in.** A transition may declare `distinct-from: [<transition id>, ...]` (and `editors` for "every
   author of a save since the last release"): it is refused with a new outcome `SAME_PERSON` when the performer's
   pseudonym equals the `Actor` of the latest commit carrying one of those `Transition` trailers since the last
   release. A CI check beside `VerifySignatures` reports every release commit in the history that violates its
   workflow's rule; it applies the current workflow from the commit given with `--since` (default: the whole
   history) and its usage guide states that limit (owner, 2026-12-08, second grilling, Q9). Decided (owner,
   2026-12-08): off by default; it applies only where a
   transition declares `distinct-from`, and the CI check reports only on such workflows.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
5. **Deadline rules of the application.** Extend `Deadline` with an offset on a field (`field: aware-at`,
   `offset: PT72H`), a `met-by: <field>` that ends the deadline when the field is set, and a computed status `OPEN`,
   `MET`, `MISSED` returned by `Deadlines` (never stored). Domain names such as `gdpr-art33` are ids in the application's
   configuration only.
   **Decided (owner, 2026-12-08, second grilling, Q24):** the offset field must be `"format": "date-time"`; a
   `"format": "date"` field is accepted only with a whole-day offset (`P3D`), counted from the start of that day in
   UTC; any other combination is `MALFORMED` at load.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documentation.** GDR-FORMS-5, -6 extended (new requirements numbered on); design, usage, the ADR of PLAN-15
   amended; the state diagram updated.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
7. The names the configuration may use are settled (operator and handle-open, 2026-12-23). (a) The `id` of a kind never changes once a document is saved under it: GDR-FORMS-15 states it as a requirement (today only `git-forms/doc/design.adoc`:2054), and `usage.adoc` and the Javadoc of `KindConfiguration` tell an administrator what breaks (documents `MALFORMED`, also in history reads, and stored document links). No former ids. (b) `kinds.yaml` accepts and ignores a key starting with `x-` at every mapping level, as the workflow file does since PLAN-15; every other unknown key stays `MALFORMED`. (c) The prefix `gdr-` is reserved in schemas: a keyword starting with `gdr-` the library does not know, or a `format` value starting with `gdr-` it does not know, makes the schema `MALFORMED` at load, checked at schema objects only, so a property may still be named so; the detail quotes nothing of the schema. (b) and (c) get their requirement line in `git-forms.adoc`
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer

## Inbound from the descriptor-contracts finding (2026-12-14)

`inbox/data-contracts-ingestion-2026-12-14-001.md` (operator, read at `ea18209`; line numbers there have moved) proposes one contract rule for the descriptors. A lead from a read-only analysis, spot-checked by the orchestrator (the unknown-key divergences in `git-forms`, `git-directory` and `git-store` hold). Not a deliverable of this plan unless the plan has room; the owner decides.

- **D8**: a `when` or deadline field that names no property of the schema is refused at load or logged once per load, decided in advance and written in the workflow design; deliverable 5's schema cross-check is where it belongs.

## Standing Constraints

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine.
- **Owner decisions are applied, not re-asked:** the four-eyes default and the outcome names
  (`DOCUMENT_FROZEN`, `CHANGED_SINCE_REVIEW`, `SAME_PERSON`) were decided on 2026-12-08; any other name the UI and
  the library spell differently goes to the owner through the question tool, with a recommendation.
- **Data protection (GDR-NFR-3):** outcomes and logs name no pseudonym, field value or document name.
- **Conventions of `AGENTS.md`:** results instead of exceptions for expected outcomes, `CuiLogger` with the module's
  `LogRecord` holder, JUnit 5, `cui-test-generator`, EasyMock (HO-12), Javadoc on every public type and method.
- **No test verifies a document** (owner, 2026-12-04). Design and guides written to the rules of PLAN-01.
  `AGENTS.md`: only the `git-forms` paragraph of "Current state".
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
- A test per deliverable 1 to 5 fails without the change, including a concurrent save racing a frozen release and a
  release whose tip moved after the review.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19). The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- A test loads a `kinds.yaml` with an `x-` key at the root, in a kind and in `numbering`, and a test refuses another unknown key; a test refuses a schema with a misspelt `gdr-` keyword and one with a misspelt `gdr-` format, and accepts a property whose name starts with `gdr-`; GDR-FORMS-15 states that the id of a kind is fixed

## Claim Labels

- OBSERVED: the UI requirements cited in the Objective, Audit-Notary at `f40fd89`; `StoreWriter.release` optionally
  pinned to a commit id (`AGENTS.md` "Current state", `git-store`) at `e7dfc32`.
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: the pinned release is StoreWriter.finalizeVersion with expectedCommitId at StoreWriter.java:660 and :685; no method is named release. Audit-Notary half not re-read.
- HYPOTHESIS: PLAN-15 deliverable 4 (the `Transition` trailer) has landed.
  - verdict: unverifiable | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: not landed; IdentityTrailers.java:56, :59, :80 know only Actor, Identity-Verification and Source-Commit. Forward claim on PLAN-15.

## Expected Surface

- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-forms/doc/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- HYPOTHESIS: `doc/adr/`
- HYPOTHESIS: `doc/resources/diagrams/`
- HYPOTHESIS: `AGENTS.md`
- OBSERVED: `git-forms/README.adoc` (re-grounding 2026-12-23)
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/SchemaChecks.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/KindConfigurationTest.java`
- OBSERVED: `git-forms/doc/usage.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-15

## Re-grounding at `a6b18dfc` (cleanup, 2026-12-23)

The orchestrator re-read this spec against `main` at `a6b18dfc` (after #197, #199, #204, #206, #208). Where the text above
differs from a point below, the point below applies.

1. Deliverable 1: `Attachments.attach` and `detach` (#204) are further draft-write paths; the `DOCUMENT_FROZEN` refusal covers them.
2. Deliverable 3: there is no `StoreWriter.release`; the pinned finalize is `StoreWriter.finalizeVersion` with `expectedCommitId` (`StoreWriter.java:660`, `:685`), and `TransitionSave.java:315-343` already pins the finalize to the saved or resumed commit. A finalize transition takes the reviewed commit id and requires it of the tip before the pinned `finalizeVersion`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-16-workflow-integrity.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
