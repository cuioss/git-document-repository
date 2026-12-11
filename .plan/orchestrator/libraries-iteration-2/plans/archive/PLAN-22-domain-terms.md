# PLAN-22: Domain terms — a draft is finalized into a version; no "release", no "tag" above `git-core`

epic: libraries-iteration-2
workstream: WS-07

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The owner (2026-12-08): "at the domain level we should use the domain specific terms, while on the root level
(git-core) we use it like GitTag", and, choosing the term: "version, finalize from draft". Apply PLAN-18's naming ADR
(read it first) to the code and the documents.

**The domain vocabulary** (above `git-core`):

| Term | Meaning |
|---|---|
| draft | the state a user works on; never a version |
| save | stores the draft's state; the document stays open; a save is not a version |
| **finalize** | the act that freezes the saved state into the next version: numbered, signed, possibly identity-verified, never changed again |
| **version** | the result of finalize, `version 3` of a document |
| checkpoint | anchoring's point in the repository chain (a technical term, unchanged) |
| tag | the catalog-based tags of PLAN-18 to PLAN-20 only |

A business process names its own steps: a workflow transition may be called `publish`, `approve` or `sign-off` by the
application and binds to the mechanism `finalize`; the libraries do not use "publish". `git-core` keeps Git's terms
("Git tag"); a domain module's design text says "Git tag" only where it explains how a version is stored.

Today (read at `a6d44c3`) the domain calls it a release: `StoreWriter.release`, `Release` with `tag()` and `version`
(`Release.java` 39), `DocumentRelease`, `StoreReferences.TAGS`, `releaseTags`, `releaseTag` (69, 142, 156),
`StoreIndex.snapshot(tagOrCommit)` (400), the mechanism `Mechanism.RELEASE("release")` of `kinds.yaml`
(`Mechanism.java` 36), `FormsOutcome.SAVED_NOT_RELEASED` (55), `Release.branchMovedOn()`, the default of
`verify-identity` ("every release"), the gate "every release" of `STAGES_OPEN`, log texts such as "Released repository
%s, tag %s at commit %s" (`GitStoreLogMessages.java` 87, 205, 215), about 800 occurrences of "release" in main code and
670 in the documents. Nothing has been released and no repository is in use (owner, 2026-12-08): names, configuration
keys, outcomes and the reference layout are all free to change, without migration, alias or shim.

## Deliverables

1. **`git-store`.** `StoreWriter.release` becomes `finalizeVersion` (not `finalize`: an overload of
   `Object.finalize` is a defect, Sonar `java:S1175`); `Release` becomes `Version` (its number, commit id and stored
   reference; `branchMovedOn` renamed to what it means for a version); `DocumentRelease` and every public or
   package-private name, parameter, constant, Javadoc, log message text and outcome detail about the act or its result
   follow (`StoreReferences`: `version`/`versions` of a key, the Git namespace constant `GIT_TAGS`;
   `snapshot(versionOrCommit)`); the reference layout of versions may be renamed with them. The PR lists every rename.
   Log message ids stay. Tests follow.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core
   - Persona: implementer
2. **`git-forms`, `git-directory`, `git-timestamp`.** The mechanism `release` becomes `finalize` (`Mechanism.FINALIZE`,
   the `kinds.yaml` key and its validation), `SAVED_NOT_RELEASED` becomes `SAVED_NOT_FINALIZED`, the default of
   `verify-identity` and the gate of `STAGES_OPEN` apply to every finalize, the resumption of an incomplete finalize in
   `DocumentTransitions` and `Result.NotPerformed` speak of versions; Javadoc says "template tag" for the template
   language's own term. Tests follow.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core
   - Persona: implementer
3. **Documentation.** `doc/concepts/`, every `doc/requirements/*.adoc` that speaks of a release (wording only: no
   requirement changes its meaning; GDR-STORE-6 is named for finalizing a version), the `design.adoc`, `usage.adoc`,
   `extending.adoc`, `LogMessages.adoc` and README of the modules above `git-core`, the diagrams that label a release,
   and `AGENTS.md` (module table and paragraphs). The vocabulary table above goes into the ADR and into
   `doc/README.adoc`'s style section as the glossary.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
4. git-core types naming a commit or a tree carry the prefix Git (owner's decision of 2026-12-09, recorded in ADR-0011 on main; added from PLAN-18's landing, 2026-12-10): CommitMetadata, CommitSigning, TreeEdit, TreeOperation, RepositoryOperations.CommitInfo, RepositoryOperations.FetchCommitInput, WorktreeOperations.CommitInput and the non-public InCoreWriter.TreeSource, InCoreWriter.TreeBuilder and ReferenceUpdater.NextCommit. Adapt every user in the other modules and the documents, and rename the configuration key anchor.releases of git-store, which ADR-0011 lists too. Names only, no behaviour change, no alias or shim; releasing a lock or a reservation is not renamed.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core
   - Persona: implementer

**Not renamed** (other meanings of "release"): the Maven release of these libraries (`.github/project.yml`,
`release.current-version`, the `/release` runbook, `release.yml`), and releasing a lock or a branch reservation
(`git-core` worktrees, `releaseBranchReservation`).

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only specific
  expected exceptions, document what propagates, and state on every SPI what an implementation may throw.
- **Conventions of `AGENTS.md`:** JPMS `module-info.java`, JSpecify `@NullMarked`, results instead of exceptions for
  expected outcomes, `CuiLogger` with a `LogRecord` holder and its holder test (unique ids in level range), JUnit 5,
  `cui-test-generator`, EasyMock (approved for every module, HO-12), `DomainTermAbsenceTest`, Javadoc on every public
  type and method, license headers via `-Ppre-commit`.
- **Owner decisions are applied, not re-asked:** PLAN-18's naming ADR and the vocabulary above; a question no spec
  settles goes to the owner through the question tool.
- **Renames only:** no behaviour changes. No compatibility shim, no deprecated alias: the old names are removed.
  In `git-core` only the type renames of deliverable 4 are made (corrected 2026-12-10: ADR-0011 records the owner's
  decision of 2026-12-09; the earlier "`git-core` is not touched" no longer holds). Its "release" is a lock or a
  reservation and stays.
- **Documentation:** written to the rules of PLAN-01 (`doc/README.adoc` style section). No test verifies a document
  (owner, 2026-12-04).
- **Never touch `.github/project.yml`** or the release workflow; a rename must not reach them.
- No dependency without the owner's approval. Build through the canonical commands in `CLAUDE.md`.
  `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- No name, Javadoc, log text, outcome, configuration key or document of `git-store`, `git-forms`, `git-timestamp` or
  `git-directory` says "release" or "tag" for finalizing or a version; the remaining hits are the exceptions listed
  under "Not renamed" and the tags of WS-07. The PR lists every rename.
- A `kinds.yaml` with the mechanism `release` is refused like any unknown mechanism; `finalize` is accepted.
- The tests that asserted the old names pass under the new ones; the log message ids are unchanged.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`; None of the ten listed git-core type names remains in code or documents outside decision records that quote the old name, the key anchor.releases is gone, every module builds against the new names, and the PR lists each old and new name.

## Claim Labels

- OBSERVED: `Release.tag()`, `StoreReferences.TAGS`, `releaseTags`, `releaseTag` and `StoreIndex.snapshot(tagOrCommit)` are public (`Release.java` 39, `StoreReferences.java` 69, 142, 156, `StoreIndex.java` 400 at `a6d44c3`).
  - verdict: corroborated | checked_at: 6987ebe | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: Release.java 39 record Release(tag, ...), StoreReferences.java 69, 142, 156, StoreIndex.java 409 snapshot(tagOrCommit)
- OBSERVED: `Mechanism.RELEASE("release")` (`Mechanism.java` 36) and `FormsOutcome.SAVED_NOT_RELEASED` (55) at `a6d44c3`.
  - verdict: corroborated | checked_at: 6987ebe | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: Mechanism.java 36 RELEASE(release), FormsOutcome.java 55 SAVED_NOT_RELEASED
- OBSERVED: "release" in `git-core` means releasing a branch reservation only (`GitCoreLogMessages.java` 74, 135 at `a6d44c3`).
  - verdict: corroborated | checked_at: 6987ebe | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: git-core main uses release only for reservations and locks (GitCoreLogMessages.java 74, 135, worktrees)

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Release.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreReferences.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreIndex.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/GitStoreLogMessages.java`
- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/Mechanism.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/FormsOutcome.java`
- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- HYPOTHESIS: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/`
- OBSERVED: `doc/concepts/`
- OBSERVED: `doc/requirements/`
- OBSERVED: `doc/README.adoc`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-forms/doc/`
- HYPOTHESIS: `git-directory/doc/`
- HYPOTHESIS: `git-timestamp/doc/`
- HYPOTHESIS: `doc/resources/diagrams/`
- OBSERVED: `AGENTS.md`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-core/README.adoc`
- OBSERVED: `git-store/README.adoc`
- OBSERVED: `git-forms/README.adoc`
- OBSERVED: `git-directory/README.adoc`
- OBSERVED: `doc/clients/`
- OBSERVED: `doc/adr/`

## Dependencies and Sequencing

- Depends on: PLAN-02, PLAN-05, PLAN-18
- Runs early, so the code plans are written in the new terms: PLAN-03, the first code plan above `git-core`, waits for
  it, and every later code plan follows PLAN-03. It runs alone, after PLAN-02, PLAN-05 and PLAN-18 have landed (owner, 2026-12-08, third grilling,
  Q1): it renames across `git-store`, `git-forms`, `git-timestamp`, the concepts and the requirements, which
  PLAN-02, PLAN-05, PLAN-08 and PLAN-18 also change. Specs staged before this
  decision still say "release"; they read it as finalize and version (their standing constraint says so).

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-22-domain-terms.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
