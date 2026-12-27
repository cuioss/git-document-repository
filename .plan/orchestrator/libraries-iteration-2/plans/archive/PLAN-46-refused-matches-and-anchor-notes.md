# PLAN-46: A refused match names its field, and the anchor notes keep within their limit

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Two defects of severity major the reading of the merged PLAN-35 (#262 `458e3c72`) found (`landings/PLAN-35.md`, M1 and M2, in the epic's
ledger); no document discloses them. After this plan a refused match against a `pattern` is reported at its field from the root of the
data, whichever check found it, and a repository with many anchored versions keeps anchoring and verifying, or is told in time.

## Deliverables

1. **A refused match names its field, also in the check of mandatory fields** (M1). `EvaluatedLocations.satisfies` validates a sub-value
   with `DataNode.at(value, pointer)` (`EvaluatedLocations.java:207`). The validator of json-schema 1.9.1 wraps the node again
   (`Validator.validate(URI, JsonNode)`, `Validator.java:136`), and the factory of the module gives a wrapped node the empty pointer
   (`DataNode.java:456`). So `MatchBudget` records the refusal relative to the sub-value. Three effects, each with a test of its own:
   - the finding names the wrong field: a property `report` with `allOf: [{properties: {mail: {pattern}}}]` and
     `unevaluatedProperties: {required: [x]}` reports a text of 4,097 characters in `report.mail` at `/mail` instead of `/report/mail`, and
     several refusals below `contains` become one;
   - `FormSchema.named` looks for the mark `gdr-personal` at the wrong place, so the finding can carry a key of a marked map, against
     GDR-FORMS-21;
   - with a list at the root under the same name, `SchemaFields.named` parses a property name as an index and a `NumberFormatException`
     leaves `required` and the completion of a stage (`SchemaFields.java:195`).
   The pointer has to survive the validation of a sub-value; returning a root node from `wrap` is the library's contract, so check what
   else reads the pointer before that is changed. The Javadoc of `DataNode.at` says what holds. A value validated twice at two places
   (the answers are kept by the identity of the value) reports each place it is refused at, or the design says why one is enough.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **The anchor notes are not read with a bound they are not written with** (M2). `AnchorNotes.notes` walks the notes tree on the bounded
   walk of `RepositoryReader` (`AnchorNotes.java:322`), `GitNotes.write` measures nothing (`GitNotes.java:211-215`). Above 200,000 entries,
   one per anchored subject and one per fan-out directory, every due check and `VerifyAnchors` fail for good, though the proofs are intact.
   The notes are flat but for the fan-out directories, so a subtree named many times is refused by its path and needs no bound of 200,000.
   **Question to the owner, before the code:** the notes get a limit of their own that fits their form, with the refusal of a write above
   it (recommended), or the limit stays and the store refuses to anchor before it is reached and says so. Either way no anchored version
   becomes unverifiable by one more anchor.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Tests PLAN-35 left out.** A tree above the bound below `CloneReader`, `ListDocuments` and the anchor notes; the draft and the absence
   of `refs/applying/` after a save refused for its tree (`OversizedTreeTest.ownCommitRefused`, which the design cites for the kept draft).
   The two helpers of `TreeBoundTest` (:74, :79) declare no `throws Exception`.
   - Skills: pm-dev-java:junit-core
   - Persona: implementer
4. **Documents.** Each says what the code does at the plan's head:
   - while `main` is held no finalize goes on: `doc/requirements/git-store.adoc:467` against `:454`, `git-store/doc/usage.adoc:630-631`;
   - `required` can answer `Invalid`: `git-forms/doc/usage.adoc:728`, `git-forms/doc/design.adoc:605`, the Javadoc of `StageChecks` (:176);
   - the bound in the Javadoc of `RepositoryReader.history` and in the sentence of `AGENTS.md` on `blame`;
   - `ListDocuments` ends with exit code 2 while a commit above the bound lies in the history of a listed branch, also after the hold is
     released: the usage guide of `git-forms` names it and the way out;
   - `git-forms/doc/design.adoc:497-500` without the sentence of history;
   - left by PLAN-43 (#268, `landings/PLAN-43.md` m1, m2, m4): `close` refuses a counter whose next number an entry has, not every import
     with a gap, so the usage guide of `git-forms` says that an import writes the counter file first; the Javadoc of
     `AliasDocuments.documents` promises for the documents on a branch, not for one only a tag still holds; GDR-STORE-19 names the link by
     the subject hash as one of the provider `git`;
   - left by PLAN-44 (#266, `landings/PLAN-44.md` m4): ADR 0006 (:85-86), `git-store/doc/design.adoc:2292` and the Javadoc of
     `PersonDirectory.pseudonym` say with its bound that no write is authored under a pseudonym that names no entry: a save of another
     writer on an instance that has not fetched the erasure is the exception, as `git-directory/doc/usage.adoc` says;
   - the `*Fixed:*` line of SEC-D-1 names the walks that are left, and the one of FORMS-B-2 stays true with deliverable 1.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- The repository's guarantees get stricter, never weaker: every bound of #262 on a tree of a branch stays.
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
- Three tests call `required`, one of them through the completion of a stage, with the three inputs of deliverable 1: the finding is at
  `/report/mail`; no key of a marked map is named; no exception leaves the call. Each fails at `458e3c72`.
- A test reads notes above the limit of a branch tree and verifies them, or shows the refusal before the limit is reached, by the owner's
  answer. It fails at `458e3c72`.
- A test shows that a notes tree which names one subtree many times is still refused within a bounded number of reads.
- The tests of deliverable 3 exist and pass.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the pointer given to `DataNode.at` in `EvaluatedLocations.java:207` is lost, because `Factory.wrap` returns a node with the empty pointer (`DataNode.java:456`), at `458e3c72`.
  - verdict: corroborated | checked_at: aab95b36 | by: libraries-iteration-2/next | rescoped: n/a | evidence: re-read: EvaluatedLocations.java:207, DataNode.java:456 unchanged
- OBSERVED: `SchemaFields.named` calls `Integer.parseInt` on a segment below a list without a check (`SchemaFields.java:195`), at `458e3c72`.
  - verdict: corroborated | checked_at: aab95b36 | by: libraries-iteration-2/next | rescoped: n/a | evidence: re-read: SchemaFields.java:195 unchanged
- OBSERVED: `AnchorNotes.notes` uses `RepositoryReader.treeWalk` (`AnchorNotes.java:322`) and `GitNotes.write` measures no tree (`GitNotes.java:211-215`), at `458e3c72`.
  - verdict: corroborated | checked_at: aab95b36 | by: libraries-iteration-2/next | rescoped: n/a | evidence: re-read: AnchorNotes.java:322, GitNotes.java:185-215 unchanged
- HYPOTHESIS: no other caller hands the validator a node with a pointer of its own; confirm before `wrap` or `at` is changed.
  - verdict: unverifiable | checked_at: aab95b36 | by: libraries-iteration-2/next | rescoped: n/a | evidence: the run searches the callers before the change

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/GitNotes.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/TreeBound.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/adr/0006-Commits_name_pseudonyms_and_a_pluggable_person_directory_keeps_persons_in_Git_by_default.adoc`
- OBSERVED: `doc/quality-report/security-input.adoc`
- OBSERVED: `doc/quality-report/git-forms-schema.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-43
- After PLAN-43 (the same packages of `git-store` and `git-forms`; operator, 2026-12-27). PLAN-43 landed with
  #268 `aab95b36`; read again there. Beside PLAN-45 it shares `AGENTS.md`, `doc/requirements/git-core.adoc`, `git-store/doc/usage.adoc`,
  `git-core/doc/` and the test package of `git-core` (accepted by the operator, 2026-12-27): whoever lands second takes `main` in.
  Beside PLAN-47 it shares `AGENTS.md` alone.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-46-refused-matches-and-anchor-notes.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
