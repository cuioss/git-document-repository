# PLAN-44: An unreadable person entry is not "no entry"

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

One finding of severity high of the quality report (reviewed at `7169aa74`) and the half of two others that lies in `git-directory`,
split off from PLAN-35 on 2026-12-26 (operator): an unreadable entry gives its person a second pseudonym (DIR-A-1), and the YAML reader
of the module throws for one escape and reads a long value in quadratic time (FORMS-B-1, NEW-FORMS-B-1). PLAN-41 changes the same
files before this plan; every place is found again by the member the finding names.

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
   `NumberFormatException` of the YAML library by its type and answers `MALFORMED`, and sets the read buffer PLAN-35 chose for
   `YamlReader`, so one person or catalog file with one escape no longer makes the directory stale.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **Documents.** `doc/requirements/git-directory.adoc` where a decision changes it, `git-directory/doc/design.adoc`, `usage.adoc` (how an
   operator finds and repairs an unreadable entry), the Javadoc of the changed members, `AGENTS.md` where it is affected, the line
   `*Fixed:*` of DIR-A-1, the lines of FORMS-B-1 and NEW-FORMS-B-1 (nothing is left), and in `doc/quality-report/README.adoc` the places of
   DIR-A-1.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. A finding fixed in part says what is left. No other finding is marked.
- Only the findings named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway and is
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
- Every finding named in the deliverables has its line `*Fixed:*` in the quality report.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `PersonIndex` answers an entry it cannot read as empty (`PersonIndex.java:297-301`), at `2f05c866`.
  - verdict: corroborated | checked_at: 2f05c866 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 2f05c866: PersonIndex.java:297-302
- OBSERVED: `DirectoryYaml` catches only the exceptions of the YAML library and its own (`DirectoryYaml.java:139-145`), at `2f05c866`.
  - verdict: corroborated | checked_at: 2f05c866 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 2f05c866: DirectoryYaml.java:139-145
- HYPOTHESIS: the subject hash of an entry that breaks another rule can be read from its file; the run confirms it for each rule an entry can break.
  - verdict: unverifiable | checked_at: 2f05c866 | by: libraries-iteration-2/next | rescoped: n/a | evidence: the run confirms it per rule

## Expected Surface

- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `git-directory/README.adoc`
- OBSERVED: `doc/requirements/git-directory.adoc`
- OBSERVED: `doc/quality-report/git-directory-persons.adoc`
- OBSERVED: `doc/quality-report/git-forms-schema.adoc`
- OBSERVED: `doc/quality-report/README.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-35, PLAN-41
- Never beside PLAN-41 (the same files) or PLAN-35 (the quality report lines of FORMS-B-1).
- May run beside PLAN-43; they share `AGENTS.md`.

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
