# PLAN-15: Workflow format and rights — one file for library and application

epic: libraries-iteration-2
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The Audit-Notary UI defines the workflow features; both sides are unreleased, so the library adopts what belongs to it
(operator, 2026-12-08). Today the application's `workflow.yaml` (`initial`, `states`,
`transitions{id, from, to, right, step-up}`, mock: `~/git/Audit-Notary/web-mock/src/main/resources/scenarios/data/admin-category-test-note.json`,
`files[3].content`) is refused by `Workflow.parse` (unknown keys, no `mechanism`). This plan makes one format that the
library parses and the application uses unchanged, and adds the rights the library declares but never decides.

Placement (WS-06 rule): the library owns the format, the state machine, the list of transitions possible in a state
and the evidence in the commit; the application owns who holds a right and how a step-up is performed.

## Deliverables

1. **One workflow format.** Converge `Workflow.parse` with the application's file. Decided (owner, 2026-12-08):
   - transitions are identified by `id`, unique within the workflow; the library does not enforce the UI's kind
     prefix (`test-note.submit` is an id);
   - an explicit `initial` is accepted, defaulting to the first state;
   - `step-up` replaces `verify-identity`, on transitions and on the stage operations `complete` and `reopen`;
     GDR-FORMS-7 follows the name;
   - `mechanism` is optional: a transition into a state marked `finalized: true` is `finalize`, every other
     `save`, so the UI file needs no store vocabulary (owner, 2026-12-08, third grilling, Q4: the domain term of
     PLAN-18's naming ADR, not `released`; the UI may still label the step "release");
   - a state may declare `notify: <team>/<role>`, parsed and exposed as `Workflow.notify(state)`, never interpreted
     (consumed by `git-messaging-inbox`, PLAN-10);
   - keys starting with `x-` are kept for the application; every other unknown key is still `MALFORMED`;
   - a transition id starting with `gdr-` is `MALFORMED`: the prefix is reserved for the library's implicit
     transitions, such as PLAN-16's `gdr-reopen` (owner, 2026-12-08, second grilling, Q8).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **Rights declared, decided by the application.** A transition and a stage operation (`complete`, `reopen`) may
   declare `right: <name>`, an opaque string the library never interprets. `DocumentTransitions` calls an application
   callback (proposed `AccessCheck`, shaped like `IdentityVerifier`: request with the pseudonym, the document key and
   the right; result `GRANTED`, `DENIED`, `UNAVAILABLE`) before the identity check and before anything is written;
   `DENIED` ends it as a new outcome `ACCESS_DENIED`, `UNAVAILABLE` passes the store's unavailable on. Without a
   callback, a workflow that declares rights is refused at build time, as for the verifier.
   **Decided (owner, 2026-12-08, second grilling, Q7):** a state may declare `right: <name>` for the saves and draft
   saves of a document in that state, checked by the same `AccessCheck` with the same `ACCESS_DENIED`; a state
   without it stays open to every caller.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **Possible transitions of a document.** A query returning, for a document and a user, the transitions whose `from`
   is the current state, each with `{id, to, right, stepUp, finalize, granted}` — `granted` from the callback — so the
   application's `transitions[]` (`web-app/src/lib/api/types.ts:934-941` in Audit-Notary) comes from the library and
   the UI shows a refused one with its reason. It also reports whether the user may edit in the current state (the
   state's `right`, Q7).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **The transition in the commit.** Every save and release commit of a transition or stage operation carries the
   trailer `Transition: <id>` (or `Stage: <stage> complete|reopen`), written by the library beside `Actor`, so the
   history kinds of the UI (`create`, `save`, `submit`, `release`, `complete`, `reopen`) and the four-eyes check of
   PLAN-16 are derived from the repository, not from a caller's message. Reserved like `Actor` in `Attestation`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Decision and documentation.** ADR (next number) "Workflow features are defined by the application, placed by the
   WS-06 rule", with the placement table of `.plan/orchestrator/libraries-iteration-2/handover-audit-notary.md`;
   GDR-FORMS-5 and GDR-FORMS-7 extended; design, usage (the format with the UI's example), extending (`AccessCheck`).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
6. **Person-field check on every path, from PLAN-04's landing.** `PersonFieldCheckTest` runs the check (GDR-FORMS-13)
   through a submit save only. The check sits in `TransitionStep`, which a `complete`, a `reopen`, a resumed finalize
   and the first save of a numbered entry also build; add a test per path with a `gdr-person` schema: an unknown
   pseudonym is `INVALID` at the field's pointer on `complete` and `reopen`, a stale directory is `UNAVAILABLE` there, a
   numbered entry's first save with a departed pseudonym already in the draft is refused (as the design says), and a
   resumed finalize asks the directory for nothing (state it in a test, since a tip written outside
   `DocumentTransitions` would finalize an unchecked person). Delete
   `StageOperationsTest.completionWrittenInOrder`: it cannot fail, `YamlDocumentCodec.ordered` already sorts the keys.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
7. Corrections of PLAN-14's landing (landings/PLAN-14.md L3-1, L1-2, L3-2). (a) `git-forms/doc/extending.adoc` (:163-166 at `a6b18dfc`) says the index contributor of `Stages` keeps only the state and the status per stage; it keeps the name of the `gdr-title` property too, which may be personal data (GDR-NFR-3): say so, and that `Deadlines.contributor()` keeps no name. `extending.adoc` (:236-237) names `gdr-split` as the only annotation keyword: add `gdr-title`. (b) GDR-FORMS-15 refuses every read of a document whose recorded kind differs from the kind of its collection; `OutputCheck.check(repository, revision)` (`OutputCheck.java:114`) reads every document without checking `gdr.kind`. Make it refuse such a document as malformed, naming neither kind, as the requirement states; the requirement stays as written, and `VerifyOutput`, which has no kind id, stays the one documented exception in the design. (c) The Javadoc of `Deadlines.Entry` (`Deadlines.java:470-471`) names the file of another kind as a case of a `null` state.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

## Inbound from PLAN-04's landing (2026-12-14)

PLAN-04 shipped the person-field check (`format: gdr-person`, GDR-FORMS-13, landings/PLAN-04.md). Deliverable 6 is its
missing path tests. Owner question, not decided here: the requirement names the format `gdr-person` and counts a
value in a list as held as often as the tip holds it; both go beyond the owner's Q3 of 2026-12-08, and the design
cites an "owner's decision of 2026-12-13" the ledger does not hold. If the owner changes either, this plan's
workflow format (deliverable 1) is where the format name is named once.

## Inbound from the descriptor-contracts finding (2026-12-14)

`inbox/data-contracts-ingestion-2026-12-14-001.md` (operator, read at `ea18209`; line numbers there have moved) proposes one contract rule for the descriptors. A lead from a read-only analysis, spot-checked by the orchestrator (the unknown-key divergences in `git-forms`, `git-directory` and `git-store` hold). Not a deliverable of this plan unless the plan has room; the owner decides.

- **D1** (one table, one row per descriptor and configuration section: unknown-key policy, how much fails, result shape, who writes it, consequence class; each divergence kept with a reason or aligned, GDR-DIR-2 against the person-entry rule included) fits deliverable 5's ADR, or a documents-only plan.
- **D5** (a save records the configuration commit or the schema digest it was validated against) fits deliverable 4's trailer.
- Question for the owner (D10 of the finding, for Audit Notary's PLAN-03): `kinds.yaml` refuses unknown keys; are `x-` keys kept in `kinds.yaml` as this plan keeps them in workflows, or does the display descriptor live in the application's own `category.yaml`?

## Standing Constraints

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. State on the callback
  what an implementation may throw.
- **ADR-0009 holds:** the library records and calls; it never interprets a right or decides which proof is enough.
- **Owner decisions are applied, not re-asked:** the names in deliverable 1 were decided on 2026-12-08; a
  question the spec does not settle goes to the owner through the question tool, with a recommendation.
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
- A test parses the application's test-note workflow (copied as a test resource, its source named) and fails on the
  current parser; a test per deliverable 2 to 4 fails without the change.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19). The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.
- `OutputCheck.check` over a revision holding a document whose `gdr.kind` names another kind answers `MALFORMED` without naming either kind (test that fails at `a6b18dfc`); a document without `gdr.kind` is still checked as before (test); `extending.adoc` names the name in the `Stages` index and the annotation `gdr-title`.

## Claim Labels

- OBSERVED: the UI's workflow file shape (`admin-category-test-note.json`) and `WORKFLOW_STATES`
  (`web-app/src/lib/api/types.ts:434`) in Audit-Notary at `f40fd89`; `Workflow`'s public API
  (`git-forms/src/main/java/de/cuioss/git/document/forms/Workflow.java`) and the caller-supplied commit message
  (`TransitionSave.java:76`) at `e7dfc32`.
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: Workflow.java:163 parse, :99-102 keys (name/from/to/mechanism/verify-identity); TransitionSave.java:89 and :133 pass call.change().message(). Audit-Notary half not re-read.
- HYPOTHESIS: PLAN-11 deliverable 3 placed `state` in the reserved `gdr:` block.
  - verdict: corroborated | checked_at: a6b18dfc | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at a6b18dfc: Reserved.java:53 STATE_KEY = state under the reserved key gdr; TransitionStep.java:111 reads gdr.state; PLAN-11 has landed (#204).

## Expected Surface

- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-forms/doc/`
- HYPOTHESIS: `doc/adr/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- HYPOTHESIS: `AGENTS.md`
- OBSERVED: `git-forms/doc/extending.adoc` [append]
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/OutputCheck.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Deadlines.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckTest.java`
- OBSERVED: `git-forms/doc/design.adoc` [append]
- OBSERVED: `doc/requirements/git-store.adoc` (re-grounding 2026-12-23)
- OBSERVED: `git-store/doc/` (re-grounding 2026-12-23)
- OBSERVED: `doc/concepts/identity-and-signing.adoc` (re-grounding 2026-12-23)

## Dependencies and Sequencing

- Depends on: PLAN-14, PLAN-18
- Deliverable 3 (possible transitions) follows the read-access ADR of PLAN-18 (owner, 2026-12-08): a computation for
  one document and one user is a lookup returning a result; if it becomes a search over documents, it is a query record
  through `Finder`.

## Re-grounding at `a6b18dfc` (cleanup, 2026-12-23)

The orchestrator re-read this spec against `main` at `a6b18dfc` (after #197, #199, #204, #206, #208). Where the text above
differs from a point below, the point below applies.

1. Deliverable 2: #204 added `Attachments.attach` and `detach` (`Attachments.java:132`, `:174`), which write draft commits outside `DocumentTransitions` and take no workflow (constructor :100). They are draft saves of a document in its state: they fall under the state's right and call the access check.
2. Deliverable 4: GDR-STORE-13 (`doc/requirements/git-store.adoc:176-180`) reserves exactly three trailer keys, confirmed by the owner on 2026-12-16. Reserving `Transition` like `Actor` amends that requirement: ask the owner first, and give `git-forms` a `git-store` way to write the trailer.
3. Deliverable 6: `PersonFieldCheckTest:592` already covers the save of a finalize; complete, reopen, the numbered first save and the resumed finalize stay untested; `completionWrittenInOrder` is still at `StageOperationsTest.java:1202`. Read "through a submit save only" as "through transition saves only".
4. Deliverable 1: a third mechanism, `intermediate-save`, exists (`Workflow.java:52`, `:113`); it stays declarable.
5. `doc/concepts/identity-and-signing.adoc:97` names `verify-identity`; it follows the rename to `step-up`.
6. Deliverable 7 (corrections of PLAN-14) is appended from `landings/PLAN-14.md`; PLAN-15 is above the cap of six on purpose (small corrections of files it already claims).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-15-workflow-format-and-rights.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
