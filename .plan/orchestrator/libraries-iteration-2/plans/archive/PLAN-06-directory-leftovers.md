# PLAN-06: `git-directory` leftovers and the read-only `PersonDirectory`

epic: libraries-iteration-2
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings and owner decisions of the first epic for `git-directory`, and the `PersonDirectory` interface change. One container plan per module, as the first epic decided (HO-5 of `.plan/archived-orchestrators/libraries-initial-implementation/epic.md`). The items are decided; this
plan implements them, each with a test that fails without the fix, and updates the module's design and guides.

## Deliverables

1. **`PersonDirectory` read-only (HO-13).** Remove `save`, `saveUnbound`, `unbound`, `bind`, `erase` from the interface in `git-store` outright, no deprecation; drop the refusing overrides in `GitPersonDirectory` (the attested methods stay); update ADR-0006, GDR-DIR-3 and the guides. Both modules in this plan, so the build never breaks.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. **Catalog check (HO-15).** A validating catalog check (a `SaveStep` or check an application plugs into its catalog saves on the `MAIN` collection) refusing, as `MALFORMED` before the commit, a deleted entry, an unknown team `parent` and a parent cycle, reusing the read check of `Catalogs`; close open question 2 of `doc/concepts/directory-and-catalogs.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **PLAN-16's findings and PLAN-15's residue.** Entries "PLAN-16's layer-3 and layer-2 findings" and "PLAN-15's layer-3 and layer-2 findings" (the clone check in `attach`, with PLAN-03's accessor).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. **EasyMock and log test (HO-12, HO-16).** For `git-directory`.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
5. Correct the class Javadoc of GitPersonDirectory on a failed save (PLAN-01 landing L3-1, routed by the operator 2026-12-09)
   - Skills: pm-dev-java:javadoc
   - Persona: implementer

## Inbound from PLAN-03's landing (2026-12-13)

PLAN-03 landed `StoreWriter.repository()`: use it for the clone check in `attach` (deliverable 3). It changed
`PersonDirectory` and `GitPersonDirectory` (a `Caller` resolves the pseudonym; an unknown person is refused; `bind`
holds the chosen pseudonym on its own thread; `saveUnbound`, `save`, `confirm` and `erase` expect the pseudonym they
checked). The interface still declares `save`, `saveUnbound`, `unbound`, `bind` and `erase` (deliverable 1); re-read it
and `GitPersonDirectory` at `main`. The class Javadoc of deliverable 5 is still at `GitPersonDirectory.java:101` and
`PersonSave.java:67-68`. Open points, to the owner through the question tool before the code:

- `pseudonym()` answers the pseudonym a first `login()` holds in memory to every thread (decided 2026-12-08, Q2), so
  writes of that person are authored under a pseudonym with no entry; if the person later binds to another one they are
  orphaned. Keep, or refuse writes until an entry exists?
- A lead, not a finding: no direct test of the "bound meanwhile" race on the writer's path (`IdentityScopeTest` covers
  it at store level).

## Standing Constraints

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Source of every item:** `.plan/archived-orchestrators/libraries-initial-implementation/epic.md` (§ Decisions "handle-open 2026-12-07" for HO-n, § Open Defects for the
  named entries) and `.plan/archived-orchestrators/libraries-initial-implementation/landings/PLAN-NN.md`. Read the entry, **re-verify each item at the plan's own base**: an item
  already fixed (PLAN-35-exception-handling touched every module) is reported as such in the PR body, not redone; an item
  whose premise no longer holds is reported, not forced.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception, e.g. `IllegalStateException(e)`)
  is fine. Catch only the specific exceptions that are expected outcomes and document what propagates.
- **Owner decisions are applied, not re-asked** (HO-n are decided). A finding that needs a decision the ledger does not
  hold is put to the owner through the question tool, never decided by the plan.
- **EasyMock** is approved in test scope for `git-store`, `git-forms`, `git-timestamp`, `git-directory` (HO-12): declare
  it as `git-core/pom.xml` does (version from `cui-java-parent`, an approval comment of 2026-12-07) and convert the
  hand-written test doubles where EasyMock fits; real in-process stand-ins (the `HttpsServer` authority, the
  `git-testing` fixtures) stay.
- **Log-message holder test** (HO-16): one plain code test over the module's `LogRecord` holder — identifiers unique and
  each within its level's range. It reads no document.
- **No test verifies a document** (owner, 2026-12-04). Requirements change only on the owner's word; design and guides
  follow the code in the same deliverable, written to the rules of PLAN-01 (`doc/README.adoc` style section).
- `AGENTS.md`: edit only this module's "Current state" paragraph (split per module by PLAN-01).
- No dependency beyond the approved EasyMock without the owner; do not touch `.github/project.yml`. Build through the
  canonical commands in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- Every carried item is listed in the PR body as fixed (with its test), already fixed at the base, or no longer valid
  (with the evidence).
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19).
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`; The class Javadoc of `GitPersonDirectory` no longer says that a refused or failed save leaves the draft reference of the attempt in the clone until the draft expiry of the store removes it (GDR-STORE-7, `GitPersonDirectory.java` line 98 at 371ecfd): it states what the design says now, that no draft exists before `saveDraft` and the store schedules no expiry, or the sentence is gone with the removed writes of deliverable 1; read against the current code, not against the old sentence.

## Claim Labels

- OBSERVED: the items and their decisions are recorded in `.plan/archived-orchestrators/libraries-initial-implementation/epic.md` at `5a1ec57` (§ Decisions "handle-open
  2026-12-07", § Open Defects).
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: archived epic.md Open Defects line 247, handle-open over 24 items 2026-12-07 line 215
- HYPOTHESIS: line numbers cited are those of `cb00a8b`; PLAN-35 and PLAN-01 will have moved them.
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: 47 main-source files changed cb00a8b..a6d44c3, so cited lines have moved; the plan re-reads them

## Expected Surface

- HYPOTHESIS: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-directory/pom.xml`
- HYPOTHESIS: `git-directory/doc/`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/PersonDirectory.java`
- HYPOTHESIS: `doc/adr/0006-Commits_name_pseudonyms_and_a_pluggable_person_directory_keeps_persons_in_Git_by_default.adoc`
- HYPOTHESIS: `doc/requirements/git-directory.adoc`
- HYPOTHESIS: `doc/concepts/directory-and-catalogs.adoc`
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-03
- Waits for the first epic's PLAN-35-exception-handling to land. Overlaps with: the other container plans only on
  `AGENTS.md` (separate per-module paragraphs after PLAN-01).

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-06-directory-leftovers.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
