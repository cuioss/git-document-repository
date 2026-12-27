# PLAN-44: An unreadable person entry is not "no entry"

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

One finding of severity high of the quality report (reviewed at `7169aa74`) and the half of two others that lies in `git-directory`,
split off from PLAN-35 on 2026-12-26 (operator): an unreadable entry gives its person a second pseudonym (DIR-A-1), and the YAML reader
of the module throws for one escape and reads a long value in quadratic time (FORMS-B-1, NEW-FORMS-B-1). PLAN-41 (#259) changed
the same files; the claims below are read after it. Every place is found again by the member the finding names.

## Deliverables

1. **An unreadable person entry is not "no entry"** (DIR-A-1). `PersonIndex` leaves an entry that breaks a rule out, so its subject hash
   is not registered: the next `login` is `ENTRY_REQUIRED`, `create` saves a second entry with the same hash, and `erase` of the new
   pseudonym leaves the old file with name and hash on `main`. `login`, `create`, `bind` and `erase` of the pair whose subject hash the
   file holds are refused as `MALFORMED` until it is repaired, before the save and on every attempt; `entry` of the pseudonym of that
   file is no definite `NOT_FOUND`. A broken entry of another person blocks nobody. Where the file does not give its subject hash (no
   YAML, a missing or malformed hash), nobody can tell whose it is: **question to the owner, before this case is built:** whether a
   first login is then refused for every new pair, or goes on with a warning. The rules of PLAN-41 for an unreadable `erasures.yaml`
   stay.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The YAML reader of `git-directory` ends in a result and in linear time** (FORMS-B-1, NEW-FORMS-B-1). `DirectoryYaml` catches the
   `NumberFormatException` of the YAML library by its type and answers `MALFORMED`, and sets a larger read
   buffer, measured as the finding NEW-FORMS-B-1 describes (PLAN-35 does the same for `YamlReader` on its branch; neither run waits for
   the other), so one person or catalog file with one escape no longer makes the directory stale.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Three points PLAN-41 left** (`landings/PLAN-41.md` m1 to m3). (a) `doc/concepts/directory-and-catalogs.adoc:663-664` and
   `git-directory/doc/usage.adoc:609-611` say that a single administrator needs a second one to replace their own entry; prefilling the
   new entry first and erasing afterwards needs none. A test shows the order, then the documents state it. (b)
   `git-directory/doc/usage.adoc:510-511` ("no write is ever authored under a pseudonym that names no entry") and the concept ("an
   erased author writes nothing") get the bound `design.adoc:911-914` states: a save of another writer on an instance that has not
   fetched the erasure. (c) `create` and `erase` take a directory or a submodule at the path of `erasures.yaml` for a missing file
   (`PersonSave.java:835-839`), and `erase` replaces it: they are refused as for a file that is no sequence, with a test.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Documents.** `doc/requirements/git-directory.adoc` where a decision changes it, `git-directory/doc/design.adoc`, `usage.adoc` (how an
   operator finds and repairs an unreadable entry), the Javadoc of the changed members, `AGENTS.md` where it is affected, and the line
   `*Fixed:*` of DIR-A-1 in `doc/quality-report/git-directory-persons.adoc`. The places of DIR-A-1 in `doc/quality-report/README.adoc`
   and the lines of FORMS-B-1 and NEW-FORMS-B-1 are not touched: PLAN-35 changes those files beside this plan, and PLAN-43 completes
   them.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. A finding fixed in part says what is left. No other finding is marked.
- Only the findings and the points of deliverable 3 named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway and is
  then marked; every other one stays for a later plan (operator, 2026-12-25).
- Each fix starts with a test that asserts the right behaviour and fails before the fix.
- No source, test or document below `git-core/`, `git-store/`, `git-forms/`, `git-timestamp/`, `git-messaging/` or
  `git-messaging-inbox/` is changed.
- No detail, log line or commit message carries a pseudonym's name or a subject hash.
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
- A test logs in, creates, binds and erases the person of an unreadable entry that holds its subject hash: each is `MALFORMED`, and no
  second entry exists. A second person logs in and creates an entry beside it.
- Tests decode both refused inputs of FORMS-B-1 with `DirectoryYaml` as `MALFORMED`: a person directory with such a file answers its other
  members.
- A value of 3,000,000 letters is read in time that grows with its length, shown by counts or by a generous ratio and not by a fixed
  time.
- Tests: a single administrator prefills, erases the own entry, logs in and binds; `create` and `erase` over a directory at the path of
  `erasures.yaml` are refused and `main` is unchanged.
- DIR-A-1 has its line `*Fixed:*`.
- `git diff --stat origin/main` names no file below another module, and of `doc/quality-report/` only `git-directory-persons.adoc`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `PersonIndex` answers an entry it cannot read as empty (`PersonIndex.java:310-324`) and registers a subject hash only for an entry that reads (`:282-289`), at `0e8a3cf7`.
  - verdict: corroborated | checked_at: 23bd5ef4 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: git-directory unchanged since 0e8a3cf7: PersonIndex.java:310-324, :282-289
- OBSERVED: `DirectoryYaml` catches only the exceptions of the YAML library and its own (`DirectoryYaml.java:139-145`), at `0e8a3cf7`.
  - verdict: corroborated | checked_at: 23bd5ef4 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: git-directory unchanged since 0e8a3cf7: DirectoryYaml.java:128-145
- HYPOTHESIS: the subject hash of an entry that breaks another rule can be read from its file; the run confirms it for each rule an entry can break.
  - verdict: corroborated | checked_at: aab95b36 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: UnreadablePersonEntryTest, one case per rule; not above 1 MiB, not where the hash line is damaged

## Expected Surface

- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `git-directory/README.adoc`
- OBSERVED: `doc/requirements/git-directory.adoc`
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc`
- OBSERVED: `doc/quality-report/git-directory-persons.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-41
- May run beside PLAN-35 (`git-core`, `git-store`, `git-forms`) and PLAN-42 (worktrees of `git-core`); with each it shares `AGENTS.md`
  alone. The dependency on PLAN-35 was dropped on 2026-12-26: it stood for a buffer size and two lines of the quality report.
- PLAN-43 completes the lines of the quality report this plan leaves.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-44-unreadable-person-entry.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
