# PLAN-03: `git-store` leftovers

epic: libraries-iteration-2
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings and owner decisions of the first epic for `git-store`. One container plan per module, as the first epic decided (HO-5 of `.plan/archived-orchestrators/libraries-initial-implementation/epic.md`). The items are decided; this
plan implements them, each with a test that fails without the fix, and updates the module's design and guides.

## Deliverables

1. **Author from the person directory (HO-11 (3)).** Every save and release takes the author pseudonym from the selected `PersonDirectory` (`pseudonym(authority, subject)`), not from a caller-built `Author`; remove the `NOTE:` under GDR-STORE-19. Lands before PLAN-04's pseudonym check.
   **Decided (owner, 2026-12-08):** (a) the bootstrap is explicit: the person directory's own writes (`login`,
   `create`, `saveUnbound`, `save`, `confirm`, `erase` of `GitPersonDirectory`) are authored by the pseudonym the
   directory has already assigned in memory, and only other writers resolve through `pseudonym()`, so a first login
   never recurses into its own repository; (b) this plan adapts every caller of the changed save and release
   signature in `git-forms` and `git-directory` in the same change, so the build never breaks.
   **Decided (owner, 2026-12-08, second grilling, Q3):** (c) `draft`, `save` and `release` take the caller's
   `(authority, subject)` instead of a caller-built `Author`; (d) a person the directory does not know refuses the
   write with the directory's outcome passed on, nothing written; (e) a stale directory (`UNAVAILABLE`, PLAN-17)
   fails closed: no resolved author, no write; (f) the store's own commits (draft expiry, checkpoints) keep the
   `TechnicalUser`.
   **Decided (owner, 2026-12-08, third grilling, Q2):** no public `draft`, `save` or `release` signature accepts a
   pseudonym or an `Author`: the store always calls `PersonDirectory.pseudonym(authority, subject)`, and
   `GitPersonDirectory` also answers it from the pseudonyms it holds in memory for a first login in progress, so the
   bootstrap of (a) takes the same path as every other writer and no caller can skip (d). A test asserts that no
   public save signature takes a pseudonym or an `Author`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
2. **Release version bound (HO-10).** `StoreReferences` 108, 169: refuse the release that would exceed `v999999999`, with a test.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **PLAN-28 store items L3-4, L3-5, L3-7; PLAN-25's findings; PLAN-29 L3-3 (store half).** Entries "PLAN-28's ...", "PLAN-25's ...", "PLAN-29's ..." and their landings. Also PLAN-35 L3-6 (`StoreProviders` 313: a `LinkageError` other than `ServiceConfigurationError` escapes `open`), L3-9 (`AnchorVerification` 368: every stored proof held in memory before the first verify) and L3-12 (`AnchorNotes` 317: the own fan-out parser has no test against a `NoteMap`-written fanned-out tree) (first epic's `landings/PLAN-35.md`, routed by its HO-22).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. **Bare-clone accessor.** Entry "`git-store` has no accessor for the bare clone of a `StoreWriter`" (PLAN-16's finding): an accessor or check `git-directory` can use in `attach` (PLAN-06 uses it).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
5. **Missing tests.** GDR-STORE-21: the large base behind a small delta blob (HO-12); `SignatureVerification` fed a tag object above 16 MiB (PLAN-30 follow-up (c) L3-1). And the `ClassCastException` commit shape through `SignatureVerification.verify` (PLAN-35 advisory (first epic's `landings/PLAN-35.md`, routed by its HO-22)).
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-security
   - Persona: implementer
6. **EasyMock and log test (HO-12, HO-16).** Declare EasyMock, convert the doubles where it fits; one `GitStoreLogMessages` holder test.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer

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
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the items and their decisions are recorded in `.plan/archived-orchestrators/libraries-initial-implementation/epic.md` at `5a1ec57` (§ Decisions "handle-open
  2026-12-07", § Open Defects).
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: archived epic.md Open Defects line 247, handle-open over 24 items 2026-12-07 line 215
- HYPOTHESIS: line numbers cited are those of `cb00a8b`; PLAN-35 and PLAN-01 will have moved them.
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: 47 main-source files changed cb00a8b..a6d44c3, so cited lines have moved; the plan re-reads them

## Expected Surface

- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-store/src/test/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-store/pom.xml`
- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/` (callers of save and release)
- HYPOTHESIS: `git-directory/src/main/java/de/cuioss/git/document/directory/` (callers of save and release, the
  bootstrap path)
- HYPOTHESIS: `git-store/doc/`
- HYPOTHESIS: `doc/requirements/git-store.adoc`
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-02, PLAN-22
- PLAN-22 renames release to finalize and version across the store first (owner, 2026-12-08), so this plan
  is written in the new terms.
- Waits for the first epic's PLAN-35-exception-handling to land. Overlaps with: the other container plans only on
  `AGENTS.md` (separate per-module paragraphs after PLAN-01).

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-03-store-leftovers.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
