# PLAN-43: The closing record and the retention listing tell the whole truth

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Two defects of severity major the reading of the merged PLAN-37 (#256 `2f05c866`) found (`landings/PLAN-37.md`, M1 and M2, in the
epic's ledger). Both are disclosed in the guides as limits; the operator decided on 2026-12-26 to fix them. After this plan a
repository cannot be closed at a counter behind its alias, and a listing for the retention that leaves a document out says so or is
refused.

## Deliverables

1. **A repository is not closed at a counter behind its alias** (M1). `RunningNumbers.reached` answers 0 for a repository without a
   counter file whose definition has neither the registry nor an earlier counter (`RunningNumbers.java:304`), and `close` writes that
   0 for good. Input: the first repository closed at 2, the second allocated nothing and is closed with such a definition, the third
   continues the second: it gives `R-001` a second time. `close` answers a counter only when it can know it: from the counter file,
   from the earlier counter the definition continues, or 0 when the registry says that the repository has no earlier one
   (`Rollover.hasEarlier`). Without a counter file, an earlier counter and the registry it is refused as `MALFORMED` naming the
   counter path and the rule, and nothing is written. The closing also compares the path of the kind with the path of the writer
   (`StoreWriter.entry()`) without the registry too: today a kind that was not placed with `Kind.at` writes `.closed` at the root and
   answers `OK` while the counter stays open (`:228`).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A listing for the retention that leaves a document out says so** (M2). `AliasDocuments.documents()` lists the keys its indexes
   hold. A contributor that answers `null` (the one of `git-forms` does for a directory without `document.yaml`,
   `DocumentEntries.java:110-118`), and a collection indexed under another kind than the writer declares, leave documents out;
   `RepositoryDocuments.unread` does not name their collection, and an operator who reads empty keys and an empty `unread` deletes a
   repository that holds documents. The listing compares its keys with what the repository holds, read from the tips without the
   contributors: it names each collection that holds a document the keys do not show, and an index opened for a collection with
   another kind than the writer declares is refused as `MALFORMED` naming the position of the entry. The read uses the bounded walk of
   PLAN-35 and its cost is stated in the design. **Question to the owner, when the design is clear:** whether the listing names the
   documents left out, the collection only, or is refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Three small points of the same place.** (a) The check before the draft (`TransitionContext.java:204`) reads the clone as it is:
   an instance whose clone of the later repository predates its first entry, and that cannot read the earlier counter, is refused a
   number the repository would give, on every call until something else fetches. The refusal of this one case is decided after a
   fetch, or the design and the guide name the state and the way out. (b) No test crosses the day of the rollover between the check
   before the draft and an attempt of a transition: add it. (c) `git-forms/doc/extending.adoc:211` and
   `git-forms/doc/design.adoc:3596` say that `Earlier.counter` is asked for transitions only; `close` asks it too.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documents.** GDR-FORMS-24 and GDR-STORE-31 with their design sections, the limits in both usage guides (the two disclosed limits
   go), the Javadoc of the changed members, and `AGENTS.md` where it is affected.
   Left by PLAN-41 (#259): GDR-STORE-19 (`doc/requirements/git-store.adoc:302`, "a new, unlinked pseudonym") and the Javadoc of
   `PersonDirectory` (`PersonDirectory.java:40`) state the link with its bound, as `git-directory/doc/design.adoc:860` does: the
   pseudonym itself reveals no link, the subject hash in the history of the persons' repository links both until a rotation. The
   `*Fixed:*` line of DIR-A-3 then says that nothing is left. Left by PLAN-44, once it has landed: the places of DIR-A-1 in
   `doc/quality-report/README.adoc`, and in `git-forms-schema.adoc` what the lines of FORMS-B-1 and NEW-FORMS-B-1 call left. While
   PLAN-44 has not landed, these are reported and not written.
   Left by PLAN-42 (#260, `landings/PLAN-42.md` m1 and m2), text only: GDR-CORE-15 (`doc/requirements/git-core.adoc:195-200`) says that a
   release also refuses a working tree without an index while a directory below its root holds a `.git` entry, and the Javadoc of
   `WorktreeOperations.worktreeRemove` says, as the one of `releaseBranchReservation` does, that a symbolic link counts wherever it
   leads.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- The repository's guarantees get stricter, never weaker: what `2f05c866` refuses stays refused, and an entry that exists in an earlier
  repository keeps its saves (owner, PLAN-37).
- Each fix starts with a test that asserts the right behaviour and fails before the fix.
- No source, test or document below `git-directory/`, `git-timestamp/`, `git-messaging/` or `git-messaging-inbox/` is changed, unless a
  changed contract of `git-store` requires it; then the pull request says so.
- Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value.
- A question this spec does not settle goes to the owner through the question tool. A change of a public contract of another
  module is such a question.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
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
- A test closes a repository without a counter file whose definition has neither the registry nor an earlier counter: refused, no
  `.closed` at the tip. With the registry and no earlier repository it is closed at 0. The first part fails at `2f05c866`.
- A test rolls an alias over twice, with no number in the second repository: whatever definition closes it, no number exists twice.
- A test closes with a kind that lies at another path than the writer: refused, nothing written.
- A test lists an alias whose repository holds a document directory the contributor answers `null` for, and one whose collection is
  indexed under another kind: neither is `OK` with empty keys and an empty `unread`. Both fail at `2f05c866`.
- A test reaches the day of the rollover between the check before the draft and the attempt of the save: the transition is refused and
  nothing is written to the repository.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `RunningNumbers.reached` answers 0 without a counter file, an earlier counter and the registry (`RunningNumbers.java:304-306`), and `Closing.apply` writes that counter (`:475-492`), at `2f05c866`.
  - verdict: corroborated | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 458e3c72: RunningNumbers.java unchanged since 2f05c866 (:302-306, :475-492)
- OBSERVED: the contributor of a kind answers `null` for a document without its document file (`DocumentEntries.java:110-118`), and `StoreIndex.isUnread` checks the name of a collection and not its kind (`StoreIndex.java:485-489`), at `2f05c866`.
  - verdict: corroborated | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 458e3c72: DocumentEntries.java:110-118 unchanged, StoreIndex.java:486-490 checks name and path only
- OBSERVED: the check before the draft reads the clone without a fetch (`TransitionContext.java:204-216`), at `2f05c866`.
  - verdict: corroborated | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 458e3c72: TransitionContext.java:202-213 unchanged, reads the clone without a fetch
- HYPOTHESIS: the tips can be compared with the keys within the bound of PLAN-35 in a time an operator accepts for a listing; measure it.
  - verdict: unverifiable | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: a measurement the run makes; the bounded walk of PLAN-35 is on main (RepositoryReader.treeWalk)

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/quality-report/git-directory-persons.adoc`
- OBSERVED: `doc/quality-report/git-forms-schema.adoc`
- OBSERVED: `doc/quality-report/README.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-35, PLAN-37
- Never beside PLAN-35 (the same packages of `git-store` and `git-forms`; operator, 2026-12-26: after it).
- PLAN-44 stays in `git-directory`; beside it this plan shares `AGENTS.md` and `doc/quality-report/git-directory-persons.adoc`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-43-rollover-closing-and-listing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
