# PLAN-41: The person directory holds what it claims about erasures and authors

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The four findings of severity medium in `doc/quality-report/git-directory-persons.adoc` (reviewed at `7169aa74`): an unreadable
list of erasures answers a definite `NOT_FOUND`, four writes accept an author who was erased, the documents say that nothing links
a new pseudonym to the erased one, and the periodic confirmation asks a question no write can answer with "no". The sources changed
since the review (#236 and later), so the lines the report names have moved: each place is found again by the member the finding
names. After this plan each claim the report quotes is true, or the document says what holds. The high finding DIR-A-1 of that file
is not part of this plan; PLAN-35 carries it.

## Deliverables

1. **An unreadable list of erasures says nothing about a pseudonym** (DIR-A-2). `PersonIndex.erasures` reads a file that is no
   sequence as empty and leaves out an item that breaks a rule, so `entry` of every erased person, or of that one, is the
   passed-on `NOT_FOUND`, which the contract defines as "has no entry". Keep serving the readable members and the readable items.
   While `erasures.yaml` or one of its items does not read, `entry` of a pseudonym without an entry is `UNAVAILABLE`, with a detail
   that names the rule and no pseudonym. The design sentence and the test `PersonResolutionTest.shouldReadErasuresWithoutSequenceAsEmpty`
   that state "read as empty" follow. The rule `pseudonym` and `create` already apply while the file does not read
   (`GitPersonDirectory.java:1408`) stays.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **Every attested write on an existing or a prefilled entry requires an author with a bound entry on the tip** (DIR-A-4).
   `erase`, `saveUnbound`, `save` and the plain `confirm` refuse only an author whose entry exists and is unbound
   (`namesUnbound`); an author whose entry is gone passes, so an instance that has not fetched pushes a commit authored by a
   former member. Use `namesBound` in these writes, before the save and on every attempt, and drop `namesUnbound`. The refusal
   keeps the outcome and detail the other writes give. The design sentence that admits the weaker check for the plain `confirm`
   follows.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **The documents say what links a new pseudonym to an erased one** (DIR-A-3). The subject hash depends on authority and subject
   only, the erased entry stays in the history of `main` with its line `subject-hash`, and the new entry of the same person carries
   the same line. State what holds: the pseudonym itself reveals no link; the history of the persons' repository links both through
   the subject hash until a rotation and the deletion of the old repository, its clones and backups; a reader of a content
   repository alone sees no link. Places: `git-directory/doc/design.adoc` (two), `git-directory/doc/usage.adoc`,
   `git-directory/doc/extending.adoc`, the Javadoc of `GitPersonDirectory` (three), `doc/concepts/identity-and-signing.adoc`,
   and _What Has to Be Done Right_ of `doc/concepts/data-protection.adoc`. The display name of
   `ErasureTest.shouldGiveNewPseudonymAfterErasure` and its message follow. The sentence in `doc/requirements/git-store.adoc`
   ("a new, unlinked pseudonym") and the Javadoc of `PersonDirectory` in `git-store` are NOT changed here (PLAN-37 runs in
   `git-store`); the `*Fixed:*` line names them as what is left.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
4. **The confirmation says what it cannot change** (DIR-A-8). No write changes the name or the memberships of a bound entry
   (owner's decision, `doc/requirements/git-directory.adoc`). _Staying Current_ of `doc/concepts/directory-and-catalogs.adoc` and
   _Periodic confirmation_ of `git-directory/doc/usage.adoc` state that a confirmation cannot change a team, what the search and
   the tasks of a role do meanwhile, and what an operator does instead. **Question to the owner, before the text is written:**
   whether the documents state the limit, or a write of the memberships of a bound entry is put down as an open question of the
   concept. No such write is built in this plan.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
5. **Documents.** `doc/requirements/git-directory.adoc` where a decision changes it, `git-directory/doc/design.adoc` and
   `usage.adoc`, the Javadoc of the changed members, `AGENTS.md` where it is affected, the line `*Fixed:*` of each of the four
   findings in `doc/quality-report/git-directory-persons.adoc`, and in `doc/quality-report/README.adoc` the bullet on an unreadable
   list of erasures (DIR-A-2) and the row of DIR-A-8, each naming this pull request as the rows of #234 and #249 do. One
   correction rides along: the `*Fixed:*` line of DIR-B-4 in `doc/quality-report/git-directory-catalogs.adoc` says what is left:
   `GIT_DIRECTORY-1` counts a catalog whose file is missing as loaded, as it counts one with a broken file
   (`CatalogSnapshot.catalogCount`; `landings/PLAN-39.md` m3 in the epic's ledger).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. A finding fixed in part, or answered by a document, says what is left.
  No other finding is marked, but for the places of `README.adoc` and the line of DIR-B-4 deliverable 5 names.
- Only the four findings named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway
  and is then marked; every other one stays for a later plan (operator, 2026-12-25).
- **No source, test or document below `git-core/`, `git-testing/`, `git-store/`, `git-forms/`, `git-timestamp/`, `git-messaging/`
  or `git-messaging-inbox/` is changed, and `doc/requirements/git-store.adoc` and `doc/requirements/git-forms.adoc` are not
  changed**: PLAN-37 runs beside this plan in `git-store` and `git-forms`.
- In `PersonIndex.java` the read of a person entry (the high finding DIR-A-1, PLAN-35) is left as it is.
- Each fix in code starts with a test that asserts the right behaviour and fails before the fix. The review's own tests are not in
  the repository; the evidence of each finding says what they did.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value; no detail, log line or commit message
  carries a pseudonym's name, a tag or a subject hash.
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
- Every finding named in the deliverables has its line `*Fixed:*` in the quality report, and every one fixed in code a test that
  failed before the fix.
- A test erases a person, reads the former-member marker, commits an `erasures.yaml` that is no sequence and reads `entry` of the
  erased pseudonym again: `UNAVAILABLE`, not the passed-on `NOT_FOUND`; a current member is still answered. A second case breaks
  one item of two: the pseudonym of the readable item is a former member, a pseudonym without an entry is `UNAVAILABLE`.
- A test with two instances erases the author on the first and calls `erase`, `saveUnbound`, `save` and the plain `confirm` on the
  second without a fetch: each is refused, and `main` holds no commit authored by the erased pseudonym after its erasure.
- No main source of `git-directory` calls `namesUnbound`.
- No document or Javadoc outside `git-store` and `doc/requirements/git-store.adoc` says that nothing links the new pseudonym to the
  erased one, or calls the two unlinked, without the bound deliverable 3 names.
- `git diff --stat origin/main` names no file below `git-core/`, `git-testing/`, `git-store/`, `git-forms/`, `git-timestamp/`,
  `git-messaging/` or `git-messaging-inbox/`, and neither `doc/requirements/git-store.adoc` nor `doc/requirements/git-forms.adoc`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `PersonIndex.erasures` answers `Map.of()` for a file that is no sequence and leaves out an item that breaks a rule (`PersonIndex.java:327-353`), at `5e1fbbf2`.
  - verdict: corroborated | checked_at: 5e1fbbf2 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 5e1fbbf2: PersonIndex.java:327-353 (Map.of() at :329, :339; ENTRY_SKIPPED in the loop)
- OBSERVED: `namesUnbound` guards `saveUnbound`, `save`, the plain `confirm` and `erase` (`GitPersonDirectory.java:2016`, `:2030`, `:2109`, `:2160`, `:2467`, `:3173`, `:3249`), at `5e1fbbf2`.
  - verdict: corroborated | checked_at: 5e1fbbf2 | by: libraries-iteration-2/next | rescoped: n/a | evidence: git grep at 5e1fbbf2: namesUnbound at GitPersonDirectory.java:2016, 2030, 2109, 2160, 2467, 3173, 3249
- OBSERVED: three documents of `git-directory` and three Javadoc comments of `GitPersonDirectory` say that nothing links the new pseudonym to the erased one (`git-directory/doc/design.adoc:497`, `:817`, `git-directory/doc/usage.adoc:491`, `GitPersonDirectory.java:1408`, `:3129`, `:3260`), at `5e1fbbf2`.
  - verdict: corroborated | checked_at: 5e1fbbf2 | by: libraries-iteration-2/next | rescoped: n/a | evidence: git grep at 5e1fbbf2: design.adoc:497, :817; usage.adoc:491; GitPersonDirectory.java:1408, :3129, :3260
- OBSERVED: the concept names the periodic confirmation with the question "Is your team still right?" (`doc/concepts/directory-and-catalogs.adoc:641`), at `5e1fbbf2`.
  - verdict: corroborated | checked_at: 5e1fbbf2 | by: libraries-iteration-2/next | rescoped: n/a | evidence: git grep at 5e1fbbf2: directory-and-catalogs.adoc:641
- HYPOTHESIS: `entry` can answer `UNAVAILABLE` for a pseudonym without an entry while the erasures do not read without a change of the contract `PersonDirectory` of `git-store`; when it cannot, the owner is asked.
  - verdict: corroborated | checked_at: 0e8a3cf7 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: PersonDirectory.java:82-87 unchanged; GitPersonDirectory.java:1067-1073 answers UNAVAILABLE

## Expected Surface

- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `git-directory/README.adoc`
- OBSERVED: `doc/requirements/git-directory.adoc`
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- OBSERVED: `doc/concepts/identity-and-signing.adoc`
- OBSERVED: `doc/quality-report/git-directory-persons.adoc`
- OBSERVED: `doc/quality-report/git-directory-catalogs.adoc`
- OBSERVED: `doc/quality-report/README.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-39
- May run beside PLAN-37, which stays in `git-store` and `git-forms`; they share `AGENTS.md`.
- Overlaps with: PLAN-35 (`git-directory`, `PersonIndex.java` among it, `doc/requirements/`, the quality report); never beside it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-41-persons-erasure-and-authors.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
