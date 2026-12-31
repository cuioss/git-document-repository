# PLAN-65: A save and a finalize take only what they can keep

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Eight findings of the quality report share one cause: the store takes an input it cannot keep as it is, or passes over a word it does not know, and reports success (`doc/quality-report/`: STORE-A-2, STORE-A-3, STORE-A-4 in `git-store-save.adoc`; STORE-B-2, STORE-B-3 in `git-store-drafts.adoc`; STORE-D-2 in `git-store-signatures.adoc`; NEW-CORE-B-1 in `git-core-objects.adoc`; SEC-B-2 in
`security-integrity.adoc`; read them there first, each has its evidence). After this plan a message cannot hide or imitate a trailer, an expectation that matches nothing is an answer and not silence, a finalize writes no file under another name and carries no path the owner did not allow, and a misspelled protection stops the start.

## Deliverables

1. **A message cannot hide or imitate a trailer (STORE-A-2, STORE-D-2).** `IdentityTrailers.checkMessage` (`:450`) refuses only a line that starts with `---`. Refuse as `MALFORMED` as well: a control character other than a line break and a tab, the scissors line of Git (`------------------------ >8 ------------------------` behind any comment character), and a line that has the form of a trailer the store reserves, in any case. Each has a detail that names the rule and never the message. The tests read the pushed commit with stock Git, as the evidence does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **An expected blob id is compared or refused (STORE-A-4).** `ExplicitSave` (`:442-447`) checks the form of the id only, and `SaveTrees.conflicts` (`:170-194`) looks an expectation up by the paths of the draft. A path that is no repository path is `MALFORMED`, by the rule `Binaries.draft` uses. An expectation for a path the per-attempt step writes, moves or deletes is compared on that attempt and is a conflict when it differs. One for a path nobody writes stays without effect, and the requirement and the `@param` say so.
   What #305 built for a repeat after a lost answer stays: the own former save is no conflict (`LostAnswerSaveTest`).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **A file takes the place of a directory (STORE-A-3).** A delete of `a/1` and a put of `a` in one commit is refused by `InCoreWriter.checkPaths` (`edits: overlapping path`), so the save ends as `NOT_FOUND` and a later finalize is stuck. `InCoreWriter` accepts the put when the same edits delete every file the first parent holds below it, and refuses it otherwise as today; the comparison of names without case and in both Unicode forms stays. Save and finalize then pass, in one draft and in two saves.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A finalize writes the names and the paths of its document (NEW-CORE-B-1, SEC-B-2).** `DocumentFinalization.walkChanges` (`:752-776`) reads each name as text and takes every changed path of the merge.
   - A changed name that does not survive the way from bytes to text and back is `MALFORMED`, before anything is written, as a gitlink is; onto an absent `main` too, so that the first version does not hold a name the next one refuses.
   - **Question to the owner, before the code: may a finalize of a document with a branch of its own carry a path outside the document?** (a) No: it is refused and the detail names the number of such paths (recommended: a pushed branch then cannot change a workflow, a schema or another document through an approval). (b) Yes, and the version tells the caller the number. (c) Refused unless the caller allows it for the call. It narrows GDR-STORE-6. Name in the question what an application that saves further paths onto a working branch loses, and what happens with the first version onto an absent `main`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **A misspelled key stops the start, and a commit id is documented as unchecked (STORE-B-3, STORE-B-2).** `StoreConfiguration` ignores an unknown key everywhere. In the sections only `git-store` reads (`save`, `drafts`, `fetch`, `commit`, `signing`, `anchor`, `store`, and an entry of `repositories`) it is `MALFORMED`, with the dotted key; a section of another module stays ignored. A key a provider of another module reads below `anchor` stays allowed, if there is one.
   `Binaries.open` opens any commit of the clone, held content and the drafts of others included. Reading at a commit is required (GDR-STORE-27), so the check does not change: its Javadoc, the design and the usage guide say that an application must not take the id from a request unchecked.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** GDR-STORE-3, -5, -6, -13 and GDR-STORE-27 where the behaviour changes, with their design; the designs of `git-core` (the overlapping paths) and `git-store`, the usage guides, `doc/duties.adoc` where a commit id comes from a request, and the sections of `doc/module-reference.adoc`. `*Fixed:*` lines for the eight findings.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- A refusal is a result, comes before anything is written or pushed, and leaves the draft as it is.
- No detail and no log line repeats a message, a path of a user or a value of the configuration; a dotted key of the configuration may be named.
- `git-forms`, `git-directory` and the messaging modules save and finalize through these classes: their tests stay green without a change of an assertion, or the pull request names each one and why.
- PLAN-66 runs beside this plan in `git-store`: leave `AnchorVerification`, `StoreIndex`, `ListenerDispatch`, `RepositoryGuard` and `IndexContributor` to it. PLAN-64 works in `git-forms`. All three share documents: whoever lands later takes `main` in.
- Each behaviour starts with a test that asserts the right behaviour and fails before the change.
- A question this spec does not settle goes to the owner through the question tool.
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
- The answer of the owner stands in the pull request, and a test holds it.
- For the scissors line, a NUL character and a forged `Actor` line, the save is `MALFORMED` with nothing pushed; a message with a tab, a `#` line and an ordinary `Name: value` line passes, and stock Git reads its trailers.
- `/risks/R-1.json` as an expected path is `MALFORMED`; an expectation for a path the step writes is a conflict when another user changed that file.
- A save and a finalize that replace a directory by a file succeed in one draft and in two saves; a put above a file nobody deleted is refused as today.
- A finalize of a branch with the name of the evidence (ISO-8859-1) is refused with nothing written; the same name in UTF-8 passes.
- The four misspelled keys of STORE-B-3 each stop the start and are named; `timestamp.*` and a section of the application do not.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `checkMessage` refuses a line that starts with `---` and nothing else, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read IdentityTrailers.java:450-458
- OBSERVED: an expectation is checked by its id only, and one that matches no changed path is compared only for a former save of the caller, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read ExplicitSave.java:441-447 and SaveTrees.java:170-194
- OBSERVED: `checkPaths` refuses a put at a directory of a deleted path and allows the reverse, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read InCoreWriter.java:315-341
- OBSERVED: the version of a document with a branch of its own takes every path of the merge, and names are read with `getPathString`, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentFinalization.java:627-658 and :752-776
- OBSERVED: unknown keys are ignored in every section and a test pins it, at `f4d10738`.
  - verdict: corroborated | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read StoreConfiguration.java:40-45 and StoreConfigurationTest.java:309
- HYPOTHESIS: no module above `git-store` reads a key below the sections deliverable 5 closes. Confirm before deliverable 5.
  - verdict: unverifiable | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 5
- HYPOTHESIS: no caller above `git-store` composes a message with a control character or a line in the form of a reserved trailer. Confirm before deliverable 1.
  - verdict: unverifiable | checked_at: f4d10738 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 1

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/IdentityTrailers.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveMessage.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/ExplicitSave.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SaveTrees.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/DocumentFinalization.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreConfiguration.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/Binaries.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/StoreWriter.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/CloneWrites.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/InCoreWriter.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/InCoreWriterTest.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/quality-report/`

## Dependencies and Sequencing

- Depends on: PLAN-60, PLAN-61
- After PLAN-60 (#308) and PLAN-61 (#305), both landed, which changed the save and its conflict check. Beside PLAN-66 it shares the test package and documents of `git-store`, beside PLAN-64 documents.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-65-what-a-save-and-a-finalize-take.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
