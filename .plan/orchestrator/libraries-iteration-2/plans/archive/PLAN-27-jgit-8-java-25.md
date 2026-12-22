# PLAN-27: JGit 8.0.0 and the Java 25 baseline

epic: libraries-iteration-2
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Move the libraries from JGit `7.8.1.202611041320-r` to `8.0.0.202612020050-r` and the compile target from Java 21 to
Java 25, which JGit 8.0.0 requires. Keep the behaviour `git-core` has today where 8.0.0 changes it: the validation of
explicit fetch destinations and the `files` reference format of new repositories. The orchestrator read the source diff
between the two tags on 2026-12-20: it found no change that lets a workaround of this repository be removed, so the plan
removes none.

**Owner decision of 2026-12-20 (binding, applied, not re-asked):** upgrade next — JGit 8.0.0, compile target 25, drop
Java 21 from CI. It approves the version change of the JGit dependency, the edit of `java-versions` and `java-version` in
`.github/project.yml` (never `release.current-version` or `release.next-version`), and the change of the Java sentence of
`doc/requirements/general.adoc`. The plan runs alone, after PLAN-07 and before the other queued plans.

## Deliverables

1. **The baseline.** Root `pom.xml`: JGit `8.0.0.202612020050-r` with its comment restamped against the source checked,
   and `maven.compiler.release` 25. `.github/project.yml`: `java-versions` `["25","27"]`, `java-version` `25`.
   `doc/requirements/general.adoc` (target 25, tests pass on Java 25), the build line of `AGENTS.md`, the CI line of
   `git-core/doc/design.adoc` and each `usage.adoc` that states a Java or JGit prerequisite. A consumer that manages its
   own JGit 7.x version overrides the one `git-core` declares: say in `git-core/doc/usage.adoc` that 8.0.0 is required.
   The whole build, `NativeImageMetadataTest` and the enforcer rules pass unchanged in what they allow. A plugin or test
   library that cannot read Java 25 class files is put to the owner before its version changes.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The fetch destination guard.** In 8.0.0 `FetchProcess` validates a destination only when it is expanded from a
   wildcard or a tag, no longer for an explicit refspec, and no name check was found further down the write path.
   `JGitRepositoryOperations.fetch` refuses, before the transport, every explicit destination that does not start with
   `refs/` or is no valid reference name — in `FetchInput.refSpecs` and, when that is empty, in the remote's configured
   refspecs. Outcome and detail follow the refusal of `pushRefSpecs` of the clone. Tests: a destination that climbs out
   of `refs/` writes nothing, `HEAD` as a destination is refused, and wildcard, negative and source-only refspecs behave
   as before. Design text and, if the behaviour of `GDR-CORE-n` needs a sentence, the usage guide follow.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
3. **The reference format of new repositories.** 8.0.0 `FileRepository` takes the format of a repository it creates from
   the environment variable `GIT_DEFAULT_REF_FORMAT` or the user configuration `init.defaultRefFormat` when the builder
   sets none, and `InitCommand` and `CloneCommand` offer no option for it. Every repository the libraries create (`init`,
   the cache repository, the staged clone) has the `files` format whatever the host says, through
   `BaseRepositoryBuilder.setRefStorageFormat` or an equivalent the plan proves. `git-testing` fixtures do the same, and
   `HermeticGitConfigurationExtension` hides the environment variable if JGit reads it past the empty configuration.
   A test sets each of the two host settings to `reftable` and checks the created repository. Opening an existing
   repository of either format is unchanged.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Behaviour that 8.0.0 touches is re-proven.** (a) `PackedBatchRefUpdate` changed how it packs loose references and
   still refuses a symbolic command in a batch of two or more: `ReferenceUpdater` keeps its fall-through, its tests run
   on the file backend and its Javadoc is re-read against the source. (b) With `core.commitGraph` set (default `false`)
   and a commit-graph file, `RevCommit.parseHeaders` now answers from the graph without reading the commit object: a
   test over such a repository shows that the signature verification, the branch hold and the reads through
   `RepositoryReader` still refuse a missing, oversized or malformed commit, and the plan fixes the read where one does
   not. (c) `RefUpdate.link` now throws `IllegalArgumentException` for an invalid target: the `linkHead` of the clone is
   shown unaffected or maps it. (d) The linked-working-tree reflog writer of `JGitWorktreeOperations`
   (`appendLinkedReflogs`) sanitises like the 8.0.0 `ReflogWriter`, which drops CR, LF and NUL from the identity and
   turns CR, CRLF and LF of the message into one space. (e) The `MalformedObjects` shapes raise the exceptions they are
   named with, or are renamed with the conversion in `RepositoryReader` following.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **Every version citation is true.** About 620 lines in about 120 files name JGit 7.8.x, and some documents cite
   OpenJDK 21. A claim about a class whose source file is identical between the two tags is restamped by that comparison
   (`git diff --name-only` of the two tags, recorded in the PR); a claim about a changed class is re-read in the 8.0.0
   source before it is restamped, and reworded where it no longer holds. No claim is restamped unchecked. A JDK 21 claim
   is re-checked against 25 or removed. Design documents, `README.adoc` files and `AGENTS.md` follow.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: documenter

## Standing Constraints

- **No new dependency.** Only the JGit version changes (owner, 2026-12-20); anything else is asked first.
- **Verify JGit claims** against the source of `8.0.0.202612020050-r` and name the version (`CLAUDE.md`).
- **Non-goals.** No workaround is removed without a test and a source line showing that 8.0.0 made it unnecessary. No
  modernisation to newer language or library features beyond what the pre-commit recipes rewrite (`ScopedValue` for the
  `ThreadLocal` of `ListenerDispatch` included: it removes no defect).
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code.
- **Results, not exceptions** for expected outcomes. **No test verifies a document** (owner, 2026-12-04).
- **Data protection (GDR-NFR-3):** no name, address or path in a log line, exception message or result detail.
- **Release safety.** The PR touches `.github/project.yml`, so merging it starts the Release workflow: the version guard
  must skip publishing. Check the run after the merge and record it. The merge also deploys SNAPSHOTs that need Java 25.
- Build through the canonical commands in `CLAUDE.md`. The pre-commit recipes may rewrite many files after the baseline
  change: run `verify -Ppre-commit` explicitly as the last task, commit what it rewrites in its own commit, run `verify`
  again and record both runs.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27), and `NativeImageMetadataTest` passes.
- On 8.0.0 a fetch with a hostile explicit destination writes nothing and is refused, and a repository the libraries
  create has the `files` format with each of the two host settings at `reftable`; a test proves both.
- The PR lists, per JGit class the code relies on that differs between the two tags, what changed and whether code,
  test or only the citation followed.
- A search for `7.8` in sources and documents, `.plan/` excluded, finds only claims that say why they name the old
  version.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the root `pom.xml` manages JGit `7.8.1.202611041320-r` (line 48 at `9639744e`) and sets `maven.compiler.release` 21 (line 38); `.github/project.yml` lines 15-16 set `java-versions` `["21","25","27"]` and `java-version` `21`; `doc/requirements/general.adoc` line 45 requires target Java 21.
- OBSERVED: the 8.0.0 jar from Maven Central holds class files of major version 69 and declares `Bundle-RequiredExecutionEnvironment: JavaSE-25`; the 7.8.1 jar holds major 61. Both declare the same runtime dependencies (JavaEWAH, `slf4j-api`, `commons-codec`), and neither has a `module-info`.
- OBSERVED: 8.0.0 was released 2026-12-09 as a major release with API breakage (https://projects.eclipse.org/projects/technology.jgit/releases/8.0.0); it is the only release newer than `7.8.1.202611041320-r` in the Maven Central metadata read on 2026-12-20.
- OBSERVED: in 8.0.0 `FetchProcess.isValidFetchDestination` is applied to wildcard-expanded and tag destinations only, `expandSingle` applies none, and `BatchRefUpdate`, `RefDirectory`, `RefDirectoryUpdate`, `PackedBatchRefUpdate` and `TrackingRefUpdate` call no `isValidRefName`; `RefSpec.checkValid` accepts `..`. `JGitRepositoryOperations.fetch` passes `input.refSpecs()` to `RefSpec` unchecked (line 671 at `9639744e`).
- HYPOTHESIS: an explicit destination such as `refs/../x` therefore writes a file outside `refs/` on 8.0.0 — confirm by the test of deliverable 2 (verify-at-outline).
- OBSERVED: 8.0.0 `FileRepository` reads `GIT_DEFAULT_REF_FORMAT` and `init.defaultRefFormat` when a new repository has no requested format; `InitCommand.java` is unchanged between the tags; `init`, the clone and the cache create through `Git.init()` (`JGitRepositoryOperations.java` 332, 550, 773 at `9639744e`).
- OBSERVED: unchanged between the tags and relied on by workarounds: among others `RevWalk`, `RawParseUtils`, `CanonicalTreeParser`, `DfsRefUpdate`, `ReftableBatchRefUpdate`, `PushProcess`, `BasePackPushConnection`, `Transport`, `TransportCommand`, `URIish`, `InitCommand`, `CloneCommand`.
- OBSERVED: changed between the tags and relied on: `RevCommit`, `RefUpdate`, `RefDirectory`, `PackedBatchRefUpdate`, `FetchProcess`, `TransportHttp`, `UploadPack`, `BaseRepositoryBuilder`, `FileRepository`, `FS`, `FS_POSIX`, `PackParser`, `ObjectDirectory`, `Pack`, `GC`, `ReflogWriter`, `Config`, `ObjectChecker` (and `JGitText`, which gained `cannotChangeRefStorageFormat` and lost `unableToReadPackfile`). The orchestrator read the hunks on 2026-12-20 and ran no build against 8.0.0.
- HYPOTHESIS: the sources and tests compile against 8.0.0 without a change — confirm or refute by the first build (verify-at-outline).
- HYPOTHESIS: `cui-java-parent:1.7.7` (coverage, OpenRewrite, Sonar), ArchUnit and EasyMock handle Java 25 class files — confirm or refute by the first full build and pre-commit run (verify-at-outline).
- HYPOTHESIS: `pm-mcp-core` manages a JGit version of its own for `pm-provider-git` — its module declares none (`pm-providers/pm-provider-git/pom.xml` 46 at its `287e1a86`); where the version comes from was not checked.

## Expected Surface

- OBSERVED: `pom.xml`
- OBSERVED: `.github/project.yml`
- OBSERVED: `AGENTS.md`
- OBSERVED: `doc/requirements/`
- OBSERVED: `git-core/`
- OBSERVED: `git-store/`
- OBSERVED: `git-testing/`
- OBSERVED: `git-forms/`
- OBSERVED: `git-timestamp/`
- OBSERVED: `git-directory/`

## Dependencies and Sequencing

- Depends on: PLAN-07
- Overlaps with: every staged plan (the version citations and the baseline reach every module). Each plan that was
  admissible before it (PLAN-09, PLAN-11, PLAN-19, PLAN-25) declares a dependency on this one, so it runs alone.
- Adjacent to: the credential field on `GitFetchCommitInput` requested by `pm-mcp-core` (inbox message
  `pm-mcp-core-providers-001`, 2026-12-19, not yet drained) — not part of this plan.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-27-jgit-8-java-25.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
