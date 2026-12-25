# PLAN-31: Held branches at a bounded cost, ignored listed paths, and the applied draft

epic: libraries-iteration-2
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Four defects of `git-store` and `git-core` that no other staged plan needs, so they run beside the `git-forms` plans. Three were
found by landing analyses, one by the run of PLAN-29. The operator split them out of PLAN-24 on 2026-12-24 (its deliverables 6
and 7), with the statements PLAN-10's landing found false. Lines at `7f004e68`; `git-store` and `git-core` are unchanged by #225
(`7169aa74`).

## Deliverables

1. **A held branch costs a bounded amount per fetch and save.** While a branch is held, `BranchHold.decide` starts again over the
   whole history on every fetch and every save attempt (`BranchHold.java:599-640`, the restart at :629). A later call verifies the
   commits that are new to it, not the whole history again. What is held, and before which commit, stays as it is, also after a
   change of `signing.allowed-signers` and after a rewritten branch.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The rules that restore a merge live once, in `git-core`.** `BranchHold.merged` (:825), `baseEntries` (:850) and `threeWay`
   (:863) copy the rules of `InCoreMerger`; `git-core` offers them and `BranchHold` uses them (the owner's repository pattern).
   The check whether the merger refuses a merge (`BranchHold.refused` :905, `InCoreMerger.attempt`) writes no object into the
   clone: today it writes the merged tree and, without a merge base, the empty tree (`InCoreMerger.java:224`). Check first
   whether an inserter that only computes ids (JGit `ObjectInserter.Formatter`) serves the merger; if the empty tree cannot be
   avoided, ask the owner before the clause is reworded. `ReferenceUpdates.run`, called at `BranchHold.java:585` and
   `Checkpoints.java:488`, repeats what `RepositoryReader.update` and `delete` hold: the conversion lives once.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **A listed path an ignore rule excludes is never left out silently** (operator, 2026-12-22). `WorktreeOperations.commit` with
   listed paths stages through `AddCommand` without force (`ListedPaths.stage`), so an untracked listed path that `.gitignore`,
   `info/exclude` or `core.excludesFile` excludes is skipped: the call answers `OK` without it, or that there is nothing to commit
   when it is the only path. The call refuses such a path before anything is staged, naming its place in the list and never the
   path, or stages it deliberately. The run chooses, states the choice in the Javadoc of `commit`, `git-core/doc/design.adoc` and
   GDR-CORE-20, and checks `AddCommand` against the source of JGit 8.0.0, naming the version.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc
   - Persona: implementer
4. **A save never applies an older deletion again.** `SaveAttempt.setApplied` (:499) only logs a failed write of
   `refs/applied/…`, also a refused one. When an older applied commit is recorded, the next save of the kept draft counts its
   changes from that older commit (`SaveTrees.changes` :92-97), so a file the draft deleted earlier can be deleted again over
   another writer's change. The save knows that the record is out of date and applies nothing it has applied before. The Javadoc of
   `setApplied` and `ExplicitSave` (:56) and `git-store/doc/design.adoc` (:651 and GDR-STORE-3) say what holds then.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **The statements the collection kind `PER_KEY` made false** (landings/PLAN-10.md m1 to m5). (a) For a per-key collection a
   missing target branch starts empty, not at `main`: `StoreWriter.java:222, :251, :264`, `Binaries.java:94, :128`,
   `ExplicitSave.java:68-69`, `git-store/doc/design.adoc:343, :419`. (b) A detail can name the readable key of a held per-key
   branch, which may be a pseudonym: `SaveAttempt.java:56`, `ExplicitSave.java:187`, `design.adoc:847`. (c)
   `store-reference-layout.svg` shows the per-key branch. (d) `git-as-document-persistence.adoc:186` names eight modules, and
   ADR 0012:58 one root commit per kept branch.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter

## Standing Constraints

- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value or a path of a document.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **Domain terms** above `git-core` (ADR-0011); every search is a `find` over a query record (ADR-0010).
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history.
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- **Wait for the review bots' reviews of the final head** and run the review gate after them, before the merge is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A test fetches repeatedly onto a branch that stays held and shows, by the number of commits verified or walked, that a later
  fetch does not verify the whole history again; it fails at `7f004e68`.
- Tests pin the merge rules in `git-core` for a file against a directory and for a mode-only change on both sides; `BranchHold` holds
  no copy of them; a test shows that the check of a merge, with and without a merge base, adds no object to the clone.
- A test lists a tracked changed path and an untracked path an ignore rule excludes, and a second one the ignored path alone;
  both fail at `7f004e68`.
- A test makes the write of the applied-draft reference fail while an older one is recorded, and shows that the next save leaves
  another writer's later change of a file the draft once deleted in place; it fails at `7f004e68`.
- The statements named in deliverable 5 are corrected.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `BranchHold.decide` restarts over the whole history when a kept base is given and an offending commit is found
  (`BranchHold.java:628-629`), at `7f004e68`.
  - verdict: corroborated | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 7169aa74: BranchHold.java:628-629.
- OBSERVED: `InCoreMerger.attempt` writes the merged tree of a clean merge and, without a merge base, the empty tree
  (`InCoreMerger.java`, `mergeTrees` and the Javadoc of `attempt`), at `7f004e68`.
  - verdict: corroborated | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 7169aa74: InCoreMerger.java:224 and the Javadoc of attempt.
- OBSERVED: `ListedPaths.stage` calls `AddCommand` with no force and no check of ignore rules, at `7f004e68`.
  - verdict: corroborated | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 7169aa74: ListedPaths.java stage: git.add().setAll(true), no force, no ignore check.
- OBSERVED: `SaveTrees.changes` takes the recorded applied commit whenever the draft descends from it (`SaveTrees.java:95-96`), at
  `7f004e68`.
  - verdict: corroborated | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 7169aa74: SaveTrees.java:95-96; SaveAttempt.java:499-520 only logs the result of the write.
- HYPOTHESIS: JGit's in-core merger runs with an inserter that computes ids and writes nothing; confirm in the source of JGit 8.0.0
  before building deliverable 2 on it.
  - verdict: unverifiable | checked_at: 7169aa74 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 7169aa74: a question about JGit 8.0.0 the run settles at its source.

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/BranchHold.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ReferenceUpdates.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Checkpoints.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveAttempt.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ExplicitSave.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Binaries.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/design.adoc`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/InCoreMerger.java`
- HYPOTHESIS: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/ListedPaths.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/resources/diagrams/store-reference-layout.svg`
- OBSERVED: `doc/concepts/git-as-document-persistence.adoc`
- OBSERVED: `doc/adr/0012-An_installation_has_a_content_and_a_persons_repository_and_the_persons_repository_is_rotated.adoc`
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-23, PLAN-10
- Overlaps with: PLAN-24 (`git-store`); never beside it. PLAN-24 runs after this plan.
- May run beside PLAN-30, which stays in `git-forms` and `git-messaging-inbox`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-31-held-branches-and-applied-drafts.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
