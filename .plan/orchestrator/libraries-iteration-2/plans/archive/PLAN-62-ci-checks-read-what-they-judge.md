# PLAN-62: The checks for CI read every unit and judge only what they can prove

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

`ListDocuments`, `VerifyOutput` and `VerifyFourEyes` are what an application runs in CI (`doc/duties.adoc:93-101`). Since #302 they refuse a workflow unit that holds a clause of the application, although ADR-0016 tells the application to put such clauses there (major M1 of the landing record of PLAN-59).
And `VerifyFourEyes` answers `0` where it proved nothing: on a shallow clone, on a clone without tags, and for a version whose rule was decided by an unsigned commit (`doc/quality-report/security-integrity.adoc`, SEC-B-8 and SEC-B-4; read them there first). After this plan the three
checks run on every unit the application itself can load, and an exit `0` of `VerifyFourEyes` says what was checked and by which signatures it was decided.

## Deliverables

1. **The three checks read a unit with clauses of the application.** `ListDocuments.kindsWith` (`:334`) and `VerifyOutput` (`:196`) parse in the standard dialect, and `VerifyFourEyes` reads through the first. The run is told the clauses: an option `--clause <place>:<keyword>`, given once per clause, for the places `header`, `state` and `act`, the same for all three classes and in any order with `--path` and `--since`; it accepts every value and interprets none.
   Without the option an unknown clause stays `MALFORMED`, with `2`, so a typing error is still found; the option does not switch that off for other words. A keyword the engine does not take and an unknown place are a usage error that does not repeat the argument. A public overload of `run` that takes a `DocumentDialect` lets an application with a main class of its own use its real clauses, with their checks.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **A run that could not see everything does not pass (SEC-B-8).** `VerifyFourEyes` on a repository with a shallow boundary ends with `2`, as `VerifySignatures` and `VerifyAnchors` do. The run prints what it checked first, `kinds=<n> versions=<n>`, the kinds being those with the rule. No version at all, with a kind that has the rule, ends with `2` and a message of its own, as the owner decided for `VerifyAnchors` on 2026-12-27 (`VerifyAnchorsTest.noSubjectExitsTwo`); versions left out by `--since` are counted and named apart and are no such case.
   An alias of which no kind has the rule ends with `0` and says `kinds=0`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **The rule is decided by verified commits only (SEC-B-4).** An option `--allowed-signers <file>` of `VerifyFourEyes`: every commit the rule read for a version, the version commit included, must have a valid signature by `SignatureVerification` of `git-store`; a version decided by one that has none is printed as `<reference> <version commit> UNVERIFIED <transition>` and ends the run with `1`. A version that breaks the rule is told so whatever its signatures say. A key restricted by `paths` counts as `VerifySignatures` counts it.
   Without the option the run works as today and prints on standard error that signatures were not read. The file comes from the trusted CI configuration, never from the checkout: the usage line and the guide say it as those of `VerifySignatures` do.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
4. **The history is read once.** `VerifyFourEyes.check` reads the commits since the version before again for every commit that names a transition with the rule, so a version with many such saves costs their square (m1 of the landing record of PLAN-49), and `CloneReader.changedContentOutside` lists the directory of each found commit and of its parents twice (m1 of PLAN-58). Read the commits of a version once and answer each of its rules from that list; a commit is verified once per run.
   The results stay those of today for a merged history: the commits a rule reads are those in the history of the commit that names it, not those before it in a list. The test counts what is read, not the time.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **Documents.** GDR-FORMS-4, GDR-FORMS-11 where it names the listing, and GDR-FORMS-20 with their design; the usage guide of `git-forms` (the three sections on CI, _Known gaps_), `extending.adoc` (the limit goes), `doc/duties.adoc` (the whole history and all tags, the two checks together, where the signers come from) and the section of `doc/module-reference.adoc`. `*Fixed:*` lines for SEC-B-4 and SEC-B-8.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- PLAN-63 runs beside this plan in `git-forms` and changes the dialect, the unit and `Attachments`; it leaves `ListDocuments`, `VerifyOutput`, `VerifyFourEyes`, `VersionHistory`, `CloneReader` and `PathOption` to this plan. Both change documents of `git-forms`: whoever lands later takes `main` in.
- `VerifyFourEyes`, `ReopenOnSaveTest` and the clause `distinct-from` are replaced by step 4 of ADR-0019; its arguments and exit codes stay then. Build no more around the clause than the rule needs.
- No line of a run names a person, a key, a principal or an argument that was refused (GDR-NFR-3).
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
- A test runs each of the three classes on an alias with one kind whose unit holds a clause of the application on a state and one on a transition: with the option each run answers as for the same unit without the clauses; without it, and with a misspelled keyword beside a declared one, each ends with `2`. The first fails at `4cbf983f`.
- `VerifyFourEyes` ends with `2` on a shallow clone and on a clone without tags of a repository whose whole clone ends with `1` (the evidence of SEC-B-8), and with `0` and its counts on a sound one.
- With `--allowed-signers`, the version of SEC-B-4 whose submitter is named by an unsigned commit ends with `1` and `UNVERIFIED`; the same history signed ends with `0`; a signed one that breaks the rule prints `SAME_PERSON`.
- A test counts the commits read for one version with n and with 2n saves that name a transition with the rule: it grows with their number. The results of `FourEyesTest`, `VerifyFourEyesTest` and `VersionRulesTest` stay.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `ListDocuments` and `VerifyOutput` call `DocumentUnits.parse` without a dialect and `VerifyFourEyes` reads its kinds through `ListDocuments.kindsWith`, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read ListDocuments.java:334, VerifyOutput.java:196, VerifyFourEyes.java check
- OBSERVED: `DocumentDialect.extendedBy` takes clauses of an application and `DocumentUnits.parse` takes a dialect, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read DocumentDialect.java:158-171 and DocumentUnits.java
- OBSERVED: `VerifyFourEyes` reads neither `getShallowCommits` nor a signature and prints no count, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read the whole class and searched git-forms for getShallowCommits
- OBSERVED: `SignatureVerification.verify` and `verifyCommit` are public, walk the whole history of a reference or a commit and return the unverified commits, at `4cbf983f`.
  - verdict: corroborated | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read SignatureVerification.java:247-300
- HYPOTHESIS: one walk per run gives the unverified commits of every version, so signatures are read once however many versions there are. Confirm before deliverable 3; a new call in `git-store` is allowed when it does not.
  - verdict: unverifiable | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 3
- HYPOTHESIS: a `ClauseSpec` whose check returns nothing takes every value the text format admits at the three places. Confirm before deliverable 1.
  - verdict: unverifiable | checked_at: 4cbf983f | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: the run confirms it before deliverable 1

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/ListDocuments.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyOutput.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VerifyFourEyes.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/PathOption.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/VersionHistory.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/CloneReader.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/TransitionGuards.java`
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/KindConfiguration.java`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/SignatureVerification.java`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/quality-report/security-integrity.adoc`
- OBSERVED: `doc/duties.adoc`
- OBSERVED: `doc/module-reference.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-59
- After PLAN-59 (#302 `6267af63`, landed), whose major it closes. Beside PLAN-60 it shares documents, beside PLAN-63 `TransitionGuards.java` and documents of `git-forms`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-62-ci-checks-read-what-they-judge.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
