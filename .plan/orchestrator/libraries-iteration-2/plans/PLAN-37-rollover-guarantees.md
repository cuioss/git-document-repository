# PLAN-37: After a rollover the library holds its guarantees itself

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The reading of the merged PLAN-24 (#236 `a865e7b9`, #242 `3bba92e3`) found two defects of severity major in the rollover of an alias
(`landings/PLAN-24.md`, M1 and M2, in the epic's ledger). Each guarantee of GDR-FORMS-24 and GDR-STORE-31 holds only while the
application wires the repositories of an alias correctly, and nothing refuses a wiring that breaks it. After this plan two entries
of one alias cannot receive one number, and a listing for the retention is refused when it cannot name the documents of a
repository. M3 of the same record is deliverable 7 of PLAN-34.

## Deliverables

1. **No two entries of an alias receive one number** (M1). `TransitionStep` (`:329-337`) reads the counter of the earlier
   repository only while the later one has no counter file, and nothing stops the earlier repository from allocating afterwards:
   an instance with the old wiring, or a draft made before the day of the rollover, saves a first entry there, and the same number
   exists in both repositories. `RunningNumbers.earlier` (`:154-159`) compares the collection branch of the clone with its fetched
   tip only, so a clone that was not fetched reads a counter that is behind. `git-forms/doc/design.adoc:3512` states "the earlier
   repository takes no new entry" as the application's duty; GDR-FORMS-24 and the Javadoc (`RunningNumbers.java:125-128`) state the
   guarantee without it. The library refuses the allocation of a number in a repository of an alias that is not the one taking new
   content at that instant (`RepositoryRegistry.current`), on every attempt, and nothing is written. **Question to the owner,
   before anything is built:** how the transitions of a repository learn that a later one took over (the registry at the
   definition, or a marker in the earlier repository), and whether an entry that exists there may still be saved.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A listing for the retention names the documents of every repository or is refused** (M2). `AliasDocuments.of`
   (`AliasDocuments.java:93-110`) checks that the indexes are those of the entries of the alias and never compares the collections
   of an index with the path of its entry, and `StoreIndex.open` (`:439-455`) accepts any declared collections. With a later entry
   of another path whose index contributors come from definitions not placed with `Kind.at`, `documents()` is `OK` and empty for
   that repository and `locate` refuses its links, so an operator could delete a repository that holds documents. An index whose
   collections do not lie below the path of its entry is refused as `MALFORMED` naming the position of the entry, and a collection
   of the repository that no contributor reads is named in the listing and not left out with `OK` (m3 of the same record).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Documents.** GDR-FORMS-24 and GDR-STORE-31 with their design sections (what the library refuses and what stays the
   application's), the limits in `git-forms/doc/usage.adoc` and `git-store/doc/usage.adoc`, the Javadoc of the changed members and
   `AGENTS.md` where it is affected.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- Only the two defects named here are fixed. A minor of `landings/PLAN-24.md` is fixed when this plan rewrites the very same place
  anyway (m1, m3, m4 lie there); every other one stays.
- Each fix starts with a test that asserts the right behaviour and fails before the fix.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value or a path of a document.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history.
- Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the
  very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A test rolls an alias over, allocates a first number in the later repository and then performs a first transition of a draft in
  the earlier one: it is refused, nothing is written, and no number exists twice. The test fails at `3bba92e3`.
- A test reads the earlier counter from a clone that was not fetched since the earlier repository went on: the first entry of the
  later repository is refused, or the landing says why that state cannot give one number twice.
- A test builds `AliasDocuments` over an index whose collections lie at another path than its entry: `MALFORMED` naming the
  position, no listing. The test fails at `3bba92e3`.
- A test lists an alias whose repository holds a collection no contributor reads: the listing names it.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the later repository reads the earlier counter only while it has no counter file (`TransitionStep.java:329-337`), at `3bba92e3`.
  - verdict: corroborated | checked_at: 72bf8038 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: TransitionStep.java:329-337 (unchanged from 3bba92e3 to 72bf8038: #243 and #244 touch git-core worktrees, AGENTS.md and the land-spec skill only)
- OBSERVED: `RunningNumbers.earlier` compares the branch of the clone with its fetched tip only (`RunningNumbers.java:154-159`), at `3bba92e3`.
  - verdict: corroborated | checked_at: 72bf8038 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: RunningNumbers.java:154-159 (unchanged from 3bba92e3 to 72bf8038: #243 and #244 touch git-core worktrees, AGENTS.md and the land-spec skill only)
- OBSERVED: `AliasDocuments.of` compares the keys of the given indexes with the entries of the alias and nothing else (`AliasDocuments.java:93-110`), at `3bba92e3`.
  - verdict: corroborated | checked_at: 72bf8038 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: AliasDocuments.java:93-110 (unchanged from 3bba92e3 to 72bf8038: #243 and #244 touch git-core worktrees, AGENTS.md and the land-spec skill only)
- HYPOTHESIS: the transitions of a repository hold the registry, or can be given it, so that they can ask `current(alias, now)`; confirm at `DocumentTransitions.Definition`.
  - verdict: unverifiable | checked_at: 72bf8038 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: not read; the run settles it at DocumentTransitions.Definition (unchanged from 3bba92e3 to 72bf8038: #243 and #244 touch git-core worktrees, AGENTS.md and the land-spec skill only)

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-34
- Overlaps with: PLAN-34 and PLAN-35 (`git-store`, `git-forms`); never beside them.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-37-rollover-guarantees.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
