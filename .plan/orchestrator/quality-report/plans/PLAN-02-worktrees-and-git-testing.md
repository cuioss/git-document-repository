# PLAN-02: Working trees clean up after themselves, and git-testing isolates every test

epic: quality-report
workstream: WS-01

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The open findings on the package `worktrees` and on `git-testing`. An addition, a removal and a commit in a linked tree have edge cases that leave something behind or drop a change without a word. The isolation of the tests from the configuration of the host is not complete and is kept by hand.

## Deliverables

Each deliverable closes the findings it names. _Verified Findings_ below holds per finding what was read at `436cda02`, the
change expected, the files and the test.

1. **Working trees.** A branch that is checked out is not created again, a name becomes a valid reference name, a failed removal leaves no registration, a refused addition leaves no empty directory of its own, and the deletion of a submodule is committed.
   Findings: CORE-C-8, CORE-C-11, CORE-C-13, CORE-C-15, CORE-C-17, CORE-C-19.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The isolation of `git-testing`.** Every test class of every module runs isolated, without an annotation per class, and a test proves the isolation of the system configuration. Generated user names can be asserted absent.
   Findings: CORE-C-24, CORE-C-25, CORE-C-26, CORE-C-28, CORE-C-29, CORE-C-31/small/1, CORE-C-31/small/2, CORE-C-31/small/3, TEST-3.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **The missing tests.** Each refusal or rule named below gets the test it lacks.
   Findings: NEW-CORE-C-1, tests/small/2.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
4. **Documents and Javadoc.** The corrections below; the text states what the code does.
   Findings: CORE-C-10, CORE-C-16, CORE-C-20, CORE-C-21, CORE-C-22/small/1, CORE-C-22/small/2, CORE-C-22/small/3, CORE-C-22/small/4, CORE-C-22/small/5, CORE-C-22/small/6, CORE-C-30/small/1, CORE-C-30/small/2, CORE-C-30/small/3, CORE-C-30/small/4, CORE-C-30/small/5, CORE-C-30/small/6, CORE-C-30/small/7.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Questions to the Owner

None known. A question that comes up in the run goes to the owner through the question tool.

## Standing Constraints

- For CORE-C-17 the code changes, not the document: GDR-CORE-13 demands that every deletion is staged.
- **A finding is checked again before its fix.** One that no longer applies is named in the landing with what was read, and nothing is built for it. A finding that turns out larger than its text is reported, not grown.
- **Report file.** The quality report moves from `doc/quality-report/` into the ledger of this epic. Do not edit, move or link it, at either place: the landing message lists every finding of this spec as fixed, not applicable or left, and the orchestrator marks the report.
- **At most 80 changed files**, rewrites of the quality gate included. Count before the pull request is opened and before each push to it; when the plan would pass 80, leave the document-only findings to a follow-up and name them under Residue.
- Each change of behaviour starts with a test that asserts the right behaviour and fails before the change. A finding marked "test only" changes no main code; show that its test fails without the condition it holds.
- Write the smallest fix that closes the finding. A text that is written or changed states the current state, in sentences of at most 25 words.
- A change of behaviour updates the requirement, the design, the usage guide and the module's section in `doc/module-reference.adoc` in the same pull request.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method, `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`. Shared readers and checks live in `git-core`; no copy per module.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history.
- Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as `operator-selected: {issue-key}: {reason}`, and the key is transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every remaining key operator-selected; an `undecidable` read blocks.

## Done when

- A test class without an annotation, in each of the five modules, does not see a marker set in the configuration of the host.
- After a failed removal the path can be used for a new tree.
- The landing names every finding of this spec as fixed, not applicable (with what was read) or left (with the reason).
- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- The pull request changes at most 80 files.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every finding listed here applies at `436cda02`; the place is named under `now` in _Verified Findings_, by reading, without a build or a test run.
  - verdict: corroborated | checked_at: 7dded25e | by: quality-report/cleanup | rescoped: n/a | evidence: entries whose named files changed since 436cda02 were read again by a read-only leaf; changed entries corrected in the spec
- HYPOTHESIS: JUnit detects the extension through `META-INF/services` and `junit.jupiter.extensions.autodetection.enabled` in modules with a `module-info.java` too — confirm/refute against the JUnit user guide of the version in use and by a run at `git-testing/src/main/java/module-info.java` § `provides`; if not, annotate the classes that open a repository without the extension and stay within 80 files (verify-at-outline).

## Expected Surface

- OBSERVED: `doc/module-reference.adoc`
- OBSERVED: `doc/requirements/git-testing.adoc`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/LinkedWorktrees.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/ListedPaths.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/RepositoryReaderTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/CommitGitEntriesTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperationsTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/LinkedWorktreesTest.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/worktrees/RemovalGuardsTest.java`
- OBSERVED: `git-testing/README.adoc`
- OBSERVED: `git-testing/doc/design.adoc`
- OBSERVED: `git-testing/doc/extending.adoc`
- OBSERVED: `git-testing/doc/usage.adoc`
- OBSERVED: `git-testing/src/main/java/de/cuioss/git/document/testing/DistinctTextGenerator.java`
- OBSERVED: `git-testing/src/main/java/de/cuioss/git/document/testing/GitCredentialGenerator.java`
- OBSERVED: `git-testing/src/main/java/de/cuioss/git/document/testing/HermeticGitConfigurationExtension.java`
- OBSERVED: `git-testing/src/main/java/de/cuioss/git/document/testing/InMemoryRepositoryExtension.java`
- OBSERVED: `git-testing/src/main/java/de/cuioss/git/document/testing/MalformedObjects.java`
- OBSERVED: `git-testing/src/test/java/de/cuioss/git/document/testing/DistinctTextGeneratorTest.java`
- OBSERVED: `git-testing/src/test/java/de/cuioss/git/document/testing/GitCredentialGeneratorTest.java`
- OBSERVED: `git-testing/src/test/java/de/cuioss/git/document/testing/GitCredentialTest.java`
- OBSERVED: `git-testing/src/test/java/de/cuioss/git/document/testing/HermeticGitConfigurationTest.java`
- OBSERVED: `git-testing/src/test/java/de/cuioss/git/document/testing/MalformedObjectsTest.java`
- HYPOTHESIS: `git-store/src/test/resources/junit-platform.properties` — new file
- HYPOTHESIS: `git-store/src/test/resources/META-INF/services/org.junit.jupiter.api.extension.Extension` — new file
- HYPOTHESIS: `git-forms/src/test/resources/junit-platform.properties` — new file
- HYPOTHESIS: `git-forms/src/test/resources/META-INF/services/org.junit.jupiter.api.extension.Extension` — new file
- HYPOTHESIS: `git-timestamp/src/test/resources/junit-platform.properties` — new file
- HYPOTHESIS: `git-timestamp/src/test/resources/META-INF/services/org.junit.jupiter.api.extension.Extension` — new file
- HYPOTHESIS: `git-directory/src/test/resources/junit-platform.properties` — new file
- HYPOTHESIS: `git-directory/src/test/resources/META-INF/services/org.junit.jupiter.api.extension.Extension` — new file
- HYPOTHESIS: `git-messaging-inbox/src/test/resources/junit-platform.properties` — new file
- HYPOTHESIS: `git-messaging-inbox/src/test/resources/META-INF/services/org.junit.jupiter.api.extension.Extension` — new file

## Dependencies and Sequencing

- Depends on: PLAN-01
- Overlaps with: the documents of `git-core` with PLAN-01, which lands first
- Adjacent to: the malformed objects that tests of `git-store` copy (CORE-C-27), which PLAN-04 takes

## Verified Findings

Checked at `436cda02`, and again at `7dded25e` where a named file had changed, against code, tests and documents. Line numbers move with every merge: look for the symbol.
The full report, with the evidence of each finding, is in the ledger worktree, at
`.plan/orchestrator/quality-report/quality-report/`; reading it is optional.

### Deliverable 1

#### CORE-C-8 | low | OPEN
- now: WT/JGitWorktreeOperations.java:725-741 `newStart` checks only that the ref exists; `checkedOut` (:864) is called for existing branches only, so an unborn branch of any tree is created a second time. No test.
- fix: In `newStart`, after the `ALREADY_EXISTS` check, call `checkedOut(main, commonDir, branch)` for a new branch and answer `BRANCH_CHECKED_OUT` (pass `commonDir` into `newStart`).
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java; git-core/src/test/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperationsTest.java
- test: main tree on an orphan branch, `worktreeAdd` with `createBranch` of that name expects `BRANCH_CHECKED_OUT` and no branch (today `OK`).

#### CORE-C-11 | low | OPEN
- now: WT/LinkedWorktrees.java:132, :708-720 `claimAdminDir` takes the target's file name unchanged.
- fix: Before the claim, replace what a reference name component may not hold (space and control characters, `~^:?*[\`, `@{`, `..`, leading `.`, trailing `.` or `.lock`) by `-`, as git does.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/LinkedWorktrees.java; git-core/doc/design.adoc (GDR-CORE-12, administration directory); test git-core/src/test/java/de/cuioss/git/document/core/worktrees/LinkedWorktreesTest.java
- test: addition at a target `my tree`: `Repository.isValidRefName("worktrees/" + name + "/HEAD")` is true (false today); no installed git needed.

#### CORE-C-13 | low | OPEN
- now: WT/LinkedWorktrees.java:443-446 `delete` runs `deleteTree(worktree)` then `deleteAdmin`; a failure in the first keeps the registration over a half-deleted tree. No document names it.
- fix: Delete the administration directory also when the tree deletion fails (`try`/`finally`, no catch); the result stays `FAILED`. State in the interface that the tree is then unregistered and the rest is removed by hand (a commit in the outer tree is `PATH_REFUSED` while a `.git` file is left).
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/LinkedWorktrees.java; .../WorktreeOperations.java; git-core/doc/design.adoc; git-core/doc/usage.adoc; test .../worktrees/RemovalGuardsTest.java
- test: linked tree with a read-only directory holding tracked files; `worktreeRemove` is `FAILED` and the administration directory is gone (kept today).

#### CORE-C-15 | low | OPEN
- now: WT/JGitWorktreeOperations.java:497-525 `claimTarget` records no created parent, and sets `claimed` only after `Files.createFile`; an I/O failure there leaves a directory it created. design.adoc:1801 claims "removes what it created".
- fix: In `releaseTarget` (:573), when `!claimed && createdDirectory`, `Files.deleteIfExists(target)` (empty only). Say in the interface and design that created parent directories stay. Do not just set `claimed` before `createFile`: for a supplied directory that would delete foreign entries.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java; .../WorktreeOperations.java; git-core/doc/design.adoc
- test: document only; no seam provokes a failing `createFile` (by trace).

#### CORE-C-17 | low | OPEN
- now: neither usage.adoc "Submodules" (:607) nor the design names it; JGit `AddCommand` keeps a gitlink without a directory, so `deleted=[sub]` and `NOTHING_TO_COMMIT`. `doc/requirements/git-core.adoc` GDR-CORE-13 demands that every deletion is staged.
- fix: Not the report's limit sentence (it would contradict the requirement): after staging, drop a gitlink entry whose path is absent (`LinkedWorktrees.isPresent(..., NOFOLLOW_LINKS)`, so a denied access stays a failure) and not skip-worktree, for every change and for a listed path. The report's alternative is to name the limit in usage.adoc.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java; .../ListedPaths.java; git-core/doc/design.adoc (GDR-CORE-13); git-core/doc/usage.adoc; test .../worktrees/CommitGitEntriesTest.java
- test: committed submodule, its directory deleted: `commit` is `OK` and the tree holds no entry (today `NOTHING_TO_COMMIT`), both with and without the listed path.

#### CORE-C-19 | low | OPEN
- now: WT/LinkedWorktrees.java:184 gives `head` only when `HEAD` holds an id, so `worktreeList` answers `null` for a linked tree on a branch; `worktreeAdd` answers the commit id. Javadoc (WorktreeOperations.java:465) and design ("where recorded as a commit id") describe the null, which the report already knew.
- fix: In `worktreeList`, resolve a linked tree's branch with `RepositoryReader.reference(main, "refs/heads/<branch>")`; `head` is `null` only when unborn (and for reftable, as `withoutHead`). A damaged ref is then `FAILED`.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java; .../WorktreeOperations.java; git-core/doc/design.adoc; doc/module-reference.adoc; test .../worktrees/JGitWorktreeOperationsTest.java
- test: the listed record of an added branch tree equals the one `worktreeAdd` returned (`head` differs today).

### Deliverable 2

#### CORE-C-24 | low | OPEN
- now: TM/HermeticGitConfigurationExtension.java:211-224 `empty()` overrides `load` and `isOutdated`, not `save`. The NPE is in `git-testing/target/surefire-reports/de.cuioss.git.document.testing.CombinedFixturesTest-output.txt` (`"file" is null`).
- fix: Override `save()` of the empty configuration to do nothing.
- files: git-testing/src/main/java/de/cuioss/git/document/testing/HermeticGitConfigurationExtension.java; git-testing/doc/design.adoc; test git-testing/src/test/java/de/cuioss/git/document/testing/HermeticGitConfigurationTest.java
- test: inside the isolation `assertDoesNotThrow(() -> SystemReader.getInstance().getJGitConfig().save())` (NPE today).

#### CORE-C-25 | low | OPEN
- now: `git-core/src/test/java/de/cuioss/git/document/core/RepositoryReaderTest.java` uses `@LocalRepository` (:843, :873) without `@HermeticGitConfiguration`. The list at git-testing/doc/design.adoc:202-215 misses about 18 annotated classes (e.g. `CommitListedPathsTest`, `RepositoryStatesTest`, `CredentialEndToEndTest`, `ForeignDirectoryTest`); `ReferenceFormatFixtureTest` is not among the special cases.
- fix: Annotate `RepositoryReaderTest`; delete the list, keep the rule and the special cases (add `ReferenceFormatFixtureTest`); drop the "joins that list" text and the known gap in extending.adoc.
- files: git-core/src/test/java/de/cuioss/git/document/core/RepositoryReaderTest.java; git-testing/doc/design.adoc; git-testing/doc/extending.adoc (:71-73, :88)
- test: test only.

#### CORE-C-26 | low | OPEN
- now: git-testing/doc/design.adoc:216 "The test classes of the other modules carry none either", no reason. Four git-store classes now carry it (`LostAnswerSaveTest`, `HoldStatesTest`, `FinalizeRepeatTest`, `AppliedDraftTest`), so that sentence is also wrong; about 150 disk-opening classes of git-store, git-forms, git-timestamp, git-directory, git-messaging-inbox do not. git-messaging opens none.
- fix: Register the extension per module by JUnit auto-detection (`junit-platform.properties` plus `META-INF/services/org.junit.jupiter.api.extension.Extension` in test resources, 2 files per module) instead of annotating about 150 classes; verify the mechanism against the JUnit 6.1.3 user guide and say so in the design.
- files: {git-store,git-forms,git-timestamp,git-directory,git-messaging-inbox}/src/test/resources/junit-platform.properties and .../META-INF/services/org.junit.jupiter.api.extension.Extension; git-testing/doc/design.adoc; git-testing/doc/usage.adoc
- test: per module one test asserting that the installed `SystemReader` answers an empty user configuration and no XDG directory without an annotation (fails today).

#### CORE-C-28 | low | PARTLY
- now: `git-testing/.../GitCredentialGenerator.java` still draws 1-20 letters. In `git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java:1430-1460` the token is now a distinct text, but `assertNoSecret` still checks only token and `@`; the user name is never asserted absent, in detail or log.
- fix: Let the generator draw user name and token from `DistinctTextGenerator`; in `assertNoSecret` use a user with one character a URL encodes and assert raw and encoded user absent from detail and log records.
- files: git-testing/src/main/java/de/cuioss/git/document/testing/GitCredentialGenerator.java; git-testing/doc/design.adoc (GDR-TEST-2); tests git-testing/src/test/java/de/cuioss/git/document/testing/GitCredentialGeneratorTest.java, git-core/src/test/java/de/cuioss/git/document/core/JGitRepositoryOperationsTest.java
- test: generator test asserting the user name starts with `DistinctTextGenerator.MARKER` (fails today); the user assertion itself is test only.

#### CORE-C-29 | low | OPEN
- now: TT/HermeticGitConfigurationTest.java:369-382 `HostUserConfiguration` overrides `openUserConfig` only; system and JGit configuration are the machine's.
- fix: Let the stand-in host answer all three configurations with a marker; assert it outside and its absence inside.
- files: git-testing/src/test/java/de/cuioss/git/document/testing/HermeticGitConfigurationTest.java
- test: test only.

#### CORE-C-31/small/1 | info | OPEN
- now: TM/DistinctTextGenerator.java:46 draws `a-z`, so a value such as `...-gfade` still reads as `git describe` (the report's digit example cannot occur; letters a-f after `g` can).
- fix: Remove `g` from the alphabet.
- files: git-testing/src/main/java/de/cuioss/git/document/testing/DistinctTextGenerator.java; git-testing/doc/design.adoc (GDR-TEST-3); test git-testing/src/test/java/de/cuioss/git/document/testing/DistinctTextGeneratorTest.java
- test: the letters of many values hold no `g`.

#### CORE-C-31/small/2 | info | OPEN
- now: TM/MalformedObjects.java:573-579 `truncatedTreeBytes` encodes the name as US-ASCII.
- fix: Encode as UTF-8, as `rawModeTree` does.
- files: git-testing/src/main/java/de/cuioss/git/document/testing/MalformedObjects.java; test git-testing/src/test/java/de/cuioss/git/document/testing/MalformedObjectsTest.java
- test: a truncated tree with a non-ASCII entry name holds its UTF-8 bytes (`?` today).

#### CORE-C-31/small/3 | info | OPEN
- now: TM/InMemoryRepositoryExtension.java:108 "A repository that cannot be initialised is closed again"; only `IOException` is handled.
- fix: Narrow to "whose `create` raises an `IOException`".
- files: git-testing/src/main/java/de/cuioss/git/document/testing/InMemoryRepositoryExtension.java
- test: document only.

#### TEST-3 | low | OPEN
- now: all ten named classes still lack `@EnableGeneratorController`; three more lack it at HEAD (`GitNotesLimitTest` draws through `TestCommits.name()`, `HermeticGitConfigurationTest` through `GitGenerators.distinctTexts()`, `OutputCheckForgedReportTest` through `OutputCheckTest.Document.generate()`). Plan 66 edits `Rfc3161VerifyTest` without adding it.
- fix: Add the annotation to the 13 classes.
- files:
  - git-core (1): git-core/src/test/java/de/cuioss/git/document/core/GitNotesLimitTest.java
  - git-testing (1): git-testing/src/test/java/de/cuioss/git/document/testing/HermeticGitConfigurationTest.java
  - git-forms (5):
    - git-forms/src/test/java/de/cuioss/git/document/forms/ListDocumentsTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/NameFieldTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/PersonalDataTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/VerifyOutputTest.java
    - git-forms/src/test/java/de/cuioss/git/document/forms/OutputCheckForgedReportTest.java
  - git-timestamp (5):
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161AnchoringTest.java
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161ObtainTest.java
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/Rfc3161VerifyTest.java
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TimestampConfigurationTest.java
    - git-timestamp/src/test/java/de/cuioss/git/document/timestamp/TimestampSecretsTest.java
  - git-messaging (1): git-messaging/src/test/java/de/cuioss/git/document/messaging/MessagingConfigurationTest.java
- test: test only
- part of this plan: the class of `git-testing` only

### Deliverable 3

#### NEW-CORE-C-1 | low | OPEN
- now: WT/LinkedWorktrees.java:677 `deleteTree` does not follow links; no test in LinkedWorktreesTest, RemovalGuardsTest or CrashedAdditionTest deletes a tree holding a link to a directory outside it.
- fix: Put such a link into the tree of `deleteTree` and assert the outside content survives.
- files: git-core/src/test/java/de/cuioss/git/document/core/worktrees/LinkedWorktreesTest.java
- test: test only (turns red with `FOLLOW_LINKS`).

#### tests/small/2 | low | OPEN
- now: `git-testing/src/test/java/de/cuioss/git/document/testing/GitCredentialTest.java:70` `shouldEqualItself` compares a credential with itself.
- fix: Delete it, or compare two equal instances if no other test does.
- files: git-testing/src/test/java/de/cuioss/git/document/testing/GitCredentialTest.java
- test: test only

### Deliverable 4

#### CORE-C-10 | low | OPEN
- now: git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java:166 ff. and git-core/doc/usage.adoc say a merge is concluded "while no conflict is left after the staging" / "resolved in the working tree"; neither says that a commit of every change stages files with conflict markers as they are.
- fix: Add one sentence to both: a commit of every change takes an unresolved file with its markers; check `worktreeStatus(root).conflicting()` first.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java; git-core/doc/usage.adoc
- test: document only.

#### CORE-C-16 | low | OPEN
- now: WT/JGitWorktreeOperations.java:573-589 `releaseTarget` deletes every entry of a supplied directory; WorktreeOperations.java:76 ff. demands no exclusive use for `worktreeAdd` and promises to remove "the target directory or its contents".
- fix: Demand exclusive use of the target in the `worktreeAdd` Javadoc and in the "Exclusive use of a working tree" limit: a failed addition deletes everything in the target.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java; git-core/doc/design.adoc; git-core/doc/usage.adoc
- test: document only.

#### CORE-C-20 | info | OPEN
- now: WT/JGitWorktreeOperations.java:193-194 looks for `pre-commit`, `commit-msg`, `post-commit` only; no document names `prepare-commit-msg`, `reference-transaction`, `post-checkout`. No test installs `commit-msg`.
- fix: Name the hooks that are not looked for (interface, usage Limits); add the missing `commit-msg` refusal test.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java; git-core/doc/usage.adoc; git-core/doc/design.adoc; test .../worktrees/JGitWorktreeOperationsTest.java
- test: document only, plus test only for `commit-msg` (turns red when it leaves the list).

#### CORE-C-21 | info | PARTLY
- now: git-core/doc/design.adoc GDR-CORE-12 "Submodules" says in passing that every ignored file is deleted with the tree; the `worktreeRemove` Javadoc (WorktreeOperations.java:128 ff.) and usage.adoc do not.
- fix: One sentence in the interface: ignored files are no change and are deleted with the tree.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/WorktreeOperations.java
- test: document only.

#### CORE-C-22/small/1 | low | OPEN
- now: git-core/doc/design.adoc:1616 "GDR-CORE-12 to GDR-CORE-15 are implemented".
- fix: Name GDR-CORE-20 too.
- files: git-core/doc/design.adoc
- test: document only.

#### CORE-C-22/small/2 | low | OPEN
- now: git-core/doc/design.adoc:1627-1637: the type table has `SparseEntries` but no `ListedPaths` and no `AbandonedAddition`.
- fix: Add both rows (package-private).
- files: git-core/doc/design.adoc
- test: document only.

#### CORE-C-22/small/3 | low | OPEN
- now: git-core/src/main/java/de/cuioss/git/document/core/worktrees/LinkedWorktrees.java:58 "taken from `pm-provider-git` and changed in five points"; git-core/doc/design.adoc:1620-1622 the same; :2309 "from another tool or an earlier version".
- fix: State the current behaviour only and delete the history; the origin stays in `doc/clients/pm-mcp-core.adoc`.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/LinkedWorktrees.java; git-core/doc/design.adoc
- test: document only.

#### CORE-C-22/small/4 | low | OPEN
- now: git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java:1414-1417 and git-core/doc/design.adoc:2109-2112 still say JGit puts a conflicting path into none of its other sets.
- fix: Give the removal from the other sets as the reason (a conflicting submodule is also `modified`).
- files: the two above
- test: document only.

#### CORE-C-22/small/5 | low | PARTLY
- now: git-core/doc/usage.adoc "A merge" limit (:625) names merge, cherry-pick and revert; the "Linked working trees" section (:473) still names only "a merge in progress".
- fix: Name all three at :473.
- files: git-core/doc/usage.adoc
- test: document only.

#### CORE-C-22/small/6 | low | OPEN
- now: start-point guards and rollback are told in full in the class Javadoc (JGitWorktreeOperations.java:101 ff.), in WorktreeOperations.java:76 ff. and in design.adoc GDR-CORE-12.
- fix: Keep the order of guards and the rollback in the design; the class Javadoc refers to it, the interface keeps only the outcome contract.
- files: git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java; .../WorktreeOperations.java
- test: document only.

#### CORE-C-30/small/1 | low | OPEN
- now: git-testing/doc/design.adoc:50-51 says a later `RuntimeException` of the cleanup is suppressed; :379 ff. says an unchecked exception of the deletion propagates instead.
- fix: Limit the sentence to closing the repository and to an `IOException` of the deletion.
- files: git-testing/doc/design.adoc
- test: document only.

#### CORE-C-30/small/2 | low | OPEN
- now: git-testing/doc/design.adoc:436 "The five other modules"; seven others exist.
- fix: "The other modules".
- files: git-testing/doc/design.adoc
- test: document only.

#### CORE-C-30/small/3 | low | OPEN
- now: factory table git-testing/doc/design.adoc:244 ff. has no `rawModeTree` row; usage.adoc:152 and the class Javadoc have it.
- fix: Keep one table (usage.adoc, plus the JGit detail that only the design has) and link to it, keeping the anchor `malformed-objects`.
- files: git-testing/doc/design.adoc; git-testing/doc/usage.adoc
- test: document only.

#### CORE-C-30/small/4 | low | OPEN
- now: "each named with the JGit 8.0.0 exception it raises" in git-testing/README.adoc:39-40 and doc/module-reference.adoc:120 (moved there from AGENTS.md); MalformedObjects.java:42 "The exception each shape raises". `withoutAuthorCommit`, `withoutCommitterCommit`, `malformedCommitterCommit`, `rawModeTree` raise none at parse.
- fix: "... with the exception it raises, if any".
- files: git-testing/README.adoc; doc/module-reference.adoc; git-testing/src/main/java/de/cuioss/git/document/testing/MalformedObjects.java
- test: document only.

#### CORE-C-30/small/5 | low | OPEN
- now: doc/requirements/git-testing.adoc ends at GDR-TEST-4; `MalformedObjects`, `CommitGraphs` and the fixed `files` format have design text only.
- fix: Add GDR-TEST-5 (malformed objects) and GDR-TEST-6 (commit-graph fixture), one bullet on the `files` format under GDR-TEST-1; link from the design sections, anchors unchanged.
- files: doc/requirements/git-testing.adoc; git-testing/doc/design.adoc; git-testing/README.adoc (:"GDR-TEST-1 to GDR-TEST-4")
- test: document only.

#### CORE-C-30/small/6 | low | OPEN
- now: git-testing/doc/usage.adoc:106-121: two excerpts, one source; the first line is from `JGitRepositoryOperationsTest` (:1433), the second from `RepositoryOperationsRecordsTest` (:84).
- fix: Name both sources.
- files: git-testing/doc/usage.adoc
- test: document only.

#### CORE-C-30/small/7 | low | OPEN
- now: git-testing/doc/design.adoc:89 "Three plans met such a flake".
- fix: Delete the sentence and reword the following "These tests".
- files: git-testing/doc/design.adoc
- test: document only.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/quality-report/plans/PLAN-02-worktrees-and-git-testing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
