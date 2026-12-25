# PLAN-35: One bad input stops nobody else

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Six findings of severity high of the quality report (reviewed at `7169aa74`): a tree, a commit, a file or a value of one person ends or
holds up the work of everybody, partly also after a restart, and one unreadable person entry gives its person a second pseudonym.
After this plan the damage stays with the object that causes it.

## Deliverables

1. **A bounded walk over a tree** (SEC-D-1). A tree may name the same subtree many times, and nothing bounds the entries or the depth.
   `RepositoryReader` gets one bounded walk that counts every entry and every directory; above the bound it throws a specific
   `IOException`, as for a blob that is too large. The index, the check of restricted keys, save, finalize, the anchor notes,
   `CloneReader` and `ListDocuments` use it: the index keeps the previous entries of that source, and the hold holds that one branch.
   **Question to the owner, before anything is built:** how many entries and levels may a tree have? Bring measured sizes.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **One commit or branch stops no other branch** (STORE-D-1). `SignatureVerification` reads the committer time before it looks up the
   key (:535-537), and `BranchHold.holdAll` (:390) ends at the first branch that fails. The key is looked up first, an unknown one is
   answered without a time, a listed one with an unreadable time is listed as unverified, and the hold goes on with the other branches
   and names the one that failed.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **The YAML readers end in a result and in linear time** (FORMS-B-1, NEW-FORMS-B-1). `YamlReader` and `DirectoryYaml` catch the
   `NumberFormatException` of the YAML library by its type and answer `MALFORMED`, and both set a larger read buffer, since the default
   makes the time grow with the square of a value's length.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A `pattern` has a budget** (FORMS-B-2). The validator gets an evaluator of `pattern` that counts the reads of a match, as `Contacts`
   of `git-directory` does, and bounds the length of a matched text; an exhausted budget is a violation at the field. The module's own
   matches of property names follow the same rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **An unreadable person entry is not "no entry"** (DIR-A-1). `PersonIndex` leaves such an entry out (:301), so its person gets a second
   pseudonym, and an erasure leaves the old file. `login`, `create`, `bind` and `erase` of the pair whose subject hash the file holds are
   refused as `MALFORMED` until it is repaired; a broken entry of another person still blocks nobody.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** Requirements, designs, the limits in the guides, `AGENTS.md` and the quality report.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. In `README.adoc` the row of the finding in _The Findings That Matter
  Most_ names the pull request too. A finding fixed in part says what is left. No other finding is marked.
- Only the findings named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway;
  every other one stays for a later plan (operator, 2026-12-25).
- Each fix starts with a test that asserts the right behaviour and fails before the fix. The review's own tests are not in the
  repository; the evidence of each finding says what they did.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value or a path of a document.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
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
- Every finding named in the deliverables has a test that failed before the fix, and its line `*Fixed:*` in the quality report.
- A test indexes, fetches and saves beside a branch whose tree contains itself many times, with and without a restricted key: the
  other documents stay searchable and can be saved, also after a restart.
- A test pushes a commit with an unreadable committer time, signed with an unlisted key, while a key is restricted: `open`, `fetch` and
  `save` of other documents succeed; with a listed key the commit is reported as unverified.
- Tests decode both refused inputs of FORMS-B-1 in both readers as `MALFORMED`; a value of 3,000,000 letters is read in time that
  grows with its length, shown by counts or by a generous ratio and not by a fixed time.
- A test validates a long text under an unanchored pattern and one under a repeated group: both end as a violation at the field.
- A test logs in, creates, binds and erases the person of an unreadable entry: each is `MALFORMED`, and no second entry exists.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the committer time is read before the key is looked up (`SignatureVerification.java:535-537`), at `c0b2d9b7`.
  - verdict: corroborated | checked_at: 72bf8038 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: SignatureVerification.java:535 (unchanged from 3bba92e3 to 72bf8038: #243 and #244 touch git-core worktrees, AGENTS.md and the land-spec skill only)
- OBSERVED: `YamlReader` catches only the exceptions of the YAML library and its own (`YamlReader.java:172-177`), and `DirectoryYaml` the same
  (:139-143), at `c0b2d9b7`.
  - verdict: corroborated | checked_at: 72bf8038 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: YamlReader.java:172-177; DirectoryYaml.java:139-143 (unchanged from 3bba92e3 to 72bf8038: #243 and #244 touch git-core worktrees, AGENTS.md and the land-spec skill only)
- OBSERVED: `PersonIndex` answers an entry it cannot read as empty (`PersonIndex.java:301`), at `c0b2d9b7`.
  - verdict: corroborated | checked_at: 72bf8038 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: PersonIndex.java:297-301 (unchanged from 3bba92e3 to 72bf8038: #243 and #244 touch git-core worktrees, AGENTS.md and the land-spec skill only)
- HYPOTHESIS: the JSON Schema validator takes an own evaluator of `pattern` through `ValidatorFactory.withEvaluatorFactory`; confirm in the
  version the module uses.
  - verdict: unverifiable | checked_at: 72bf8038 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: a question about the validator library the run settles (unchanged from 3bba92e3 to 72bf8038: #243 and #244 touch git-core worktrees, AGENTS.md and the land-spec skill only)

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryReader.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `doc/requirements/`
- OBSERVED: `doc/quality-report/README.adoc` (cleanup 2026-12-25: the files that hold the findings named here)
- OBSERVED: `doc/quality-report/git-directory-persons.adoc` (cleanup 2026-12-25: the files that hold the findings named here)
- OBSERVED: `doc/quality-report/git-forms-schema.adoc` (cleanup 2026-12-25: the files that hold the findings named here)
- OBSERVED: `doc/quality-report/git-store-signatures.adoc` (cleanup 2026-12-25: the files that hold the findings named here)
- OBSERVED: `doc/quality-report/security-boundary.adoc` (cleanup 2026-12-25: the files that hold the findings named here)
- OBSERVED: `doc/quality-report/security-input.adoc` (cleanup 2026-12-25: the files that hold the findings named here)
- OBSERVED: `doc/quality-report/security.adoc` (cleanup 2026-12-25: the files that hold the findings named here)
- OBSERVED: `doc/quality-report/tests.adoc` (cleanup 2026-12-25: the files that hold the findings named here)
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-34
- Overlaps with: PLAN-24 and PLAN-34; never beside them.
- At the cap of six deliverables: each is small and closes one cause; split off deliverable 1 if the owner's answer makes it large.

## Re-grounding at `3bba92e3` (cleanup, 2026-12-25)

After #236 and #242 (PLAN-24). None of the files this spec cites changed, so its lines hold. Where the text above differs from a
point below, the point below applies.

1. An alias has a path now (GDR-STORE-30): the index, `CloneReader` and `ListDocuments` read below it. The bounded walk of
   deliverable 1 counts the whole tree it is given, whatever the path.
2. `AliasDocuments` (GDR-STORE-31) lists from the indexes and walks no tree itself; `CloneReader.isDirectory` and
   `RunningNumbers.earlier` look up one path. None of them is a user of the walk.
3. The surface names the files of `doc/quality-report/` that hold the findings, not the directory.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-35-one-bad-input-stops-nobody.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
