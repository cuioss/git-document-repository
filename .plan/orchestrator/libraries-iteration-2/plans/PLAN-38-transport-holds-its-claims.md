# PLAN-38: The transport of `git-core` holds what its documents claim

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The ten findings of severity medium in `doc/quality-report/git-core-transport.adoc` (reviewed at `7169aa74`), grouped by cause: who
authenticates a transport, what the Git configuration and the environment may change, when a cached commit is complete, and when a
leased push is refused. `JGitRepositoryOperations.java` and `RepositoryOperations.java` are unchanged since the review, so the lines
the report names hold at `ba4dcea8`. After this plan each claim the report quotes is true, or the document says what holds.

## Deliverables

1. **Only the credentials of the call authenticate a transport** (CORE-A-5, NEW-CORE-A-1). `guardedTransport`
   (`JGitRepositoryOperations.java:1603-1628`) lets a remote URL with user information through, also one a user configuration adds
   through `url.<base>.insteadOf`, and JGit sends that user before it asks the provider: a fetch without credentials is authenticated,
   and a push with one user's credentials is sent as another. Refuse a transport URL with user information as `REFUSED_BY_POLICY`
   before the transport, for `fetch`, `push` and the fetch of a clone, as `fetchCommit` does. An authenticator of the JVM
   (`java.net.Authenticator.setDefault`) answers a `401` before JGit sees it: name it in the limits of the guide (it must answer for
   `RequestorType.PROXY` only), unless the owner wants a connection class of the library's own.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The certificate check cannot be switched off unnoticed** (CORE-A-7). `http.sslVerify=false` in the Git configuration, or a
   `CredentialsProvider` that answers JGit's question to trust an invalid certificate with yes, sends the credentials of every fetch
   and push to whoever answers under the admitted host name, and JGit may write the answer into the repository or user
   configuration. **Question to the owner, before anything is built:** ignore `http.sslVerify=false` in the connection factory
   (`:1669-1712`), or name it in the guide and in GDR-CORE-2 and GDR-CORE-21. In both cases `git-core/doc/extending.adoc` says that
   the provider is also asked to trust a certificate.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **An invalid Git configuration and Git variables of the environment end in a result and change no other repository** (CORE-A-3,
   CORE-A-4, CORE-A-9). `init` (`:354-358`), `cloneIfMissing` (`:380-382`), `initCache` (`:941-947`) and `fetchCommit` (`:991-1001`)
   let the `IllegalArgumentException` of an invalid configuration value through, and the two that list a directory its
   `UncheckedIOException` (`:1771`): each is caught by its type and answered `FAILED`. `readFile` (`:1053`, `:1070-1071`) answers a
   cache with a damaged configuration as `NOT_FOUND` with `path: not a valid path`: the path is checked with
   `RepositoryReader.isRepositoryPath` before the repository is opened, and a later `IllegalArgumentException` is `FAILED`. Every
   repository is created with `builder.readEnvironment()` (`:467`), so `GIT_OBJECT_DIRECTORY`, `GIT_COMMON_DIR` and `GIT_DIR` break a
   clone or a cache or make the call work on another repository: the operations read no Git variable of the environment that names
   a directory.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A cached commit is complete, and the documents say what a fetch of one commit brings** (CORE-A-2, CORE-A-10). After a transfer
   that stored the commit object without all its trees and blobs, a repeated `fetchCommit` finds the object (`:977-981`,
   `:1135-1140`), writes the pin and answers `OK` without contacting the remote, and no later call repairs the cache. The pin
   `refs/pinned/<id>` is the sign of a complete fetch: without it the commit is fetched again. The fetch sets no depth, so the
   history of the commit comes along and `readFile` serves every ancestor: the requirement (`doc/requirements/git-core.adoc:90`),
   the design (`:807`) and the guide (`:164`) say so and that the volume is not bounded. A fetch of depth 1 is built only when the
   owner asks for it; its effect on the completeness check is tested first.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
5. **A leased push is refused whenever its lease does not hold** (CORE-A-1, CORE-A-8). A `remoteRef` that is no full name
   (`main`) loses its lease (`:905-919`): JGit completes the name and finds no lease under it, the remote moves and the call answers
   `FAILED`. A `remoteRef` that is no valid name below `refs/` is refused before the transport with a detail naming the field, as
   `fetch` refuses its destinations. A lost race on a server built on JGit over HTTPS answers `invalid old id sent`,
   `already exists` or `no such ref`, which are not in `LOST_RACE_MESSAGES` (`:285`), so the push is `REJECTED` and a save of
   `git-store` is not retried. **Question to the owner:** add the three texts to `LOST_RACE_MESSAGES`, or name them in the four
   places the report lists as usual answers of a JGit server.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** `doc/requirements/git-core.adoc` and `doc/requirements/general.adoc` where a decision changes them,
   `git-core/doc/design.adoc`, `usage.adoc` (limits) and `extending.adoc`, the Javadoc of the changed members, `AGENTS.md` where it
   is affected, and the line `*Fixed:*` of each of the ten findings in `doc/quality-report/git-core-transport.adoc`.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Quality report (operator, 2026-12-25): "update the quality report if done".** `doc/quality-report/` is the record of a review at
  `7169aa74`. A finding this plan fixes gets a line `*Fixed:* #<pull request>, <one sentence on what holds now>` below its line
  `*Severity:*`; its text and the counts of the review stay. A finding fixed in part, or answered by a document, says what is left.
  No other finding is marked. `doc/quality-report/README.adoc` is changed by PLAN-34 at the same time: this plan leaves it, and
  its landing names the rows of CORE-A-7 and CORE-A-8 there, which a later plan marks.
- Only the ten findings named here are fixed. A finding of severity low is fixed when this plan rewrites the very same place anyway;
  every other one stays for a later plan (operator, 2026-12-25).
- Each fix in code starts with a test that asserts the right behaviour and fails before the fix. The review's own tests are not in
  the repository; the evidence of each finding says what they did.
- Statements about JGit are checked against the source or documentation of JGit 8.0.0, and the version is named.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value; no detail or log line carries a
  credential or the user information of a URL.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code.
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
- A test fetches and pushes against an HTTPS server with a remote URL that carries user information, written in the configuration
  and added through `insteadOf`: each call is `REFUSED_BY_POLICY`, and no request carries credentials.
- Tests run `init`, `cloneIfMissing`, `initCache` and `fetchCommit` with an invalid configuration value and a damaged `config` file:
  each ends `FAILED`. `readFile` of a cache with a damaged configuration is `FAILED`, and of an invalid path still `NOT_FOUND`.
- Tests set `GIT_OBJECT_DIRECTORY`, `GIT_COMMON_DIR` and `GIT_DIR`: a clone, a cache and an `init` work on the directory the call
  names, and no other repository is changed.
- A test repeats `fetchCommit` after an incomplete transfer: the second call is not `OK` while the remote stays incomplete, and
  after `OK` from a complete remote the file is readable.
- A test pushes with a lease that does not hold and the `remoteRef` `main`: the call is refused naming the field, and the remote is
  unchanged.
- The owner's answers on the certificate check and on the three texts of a JGit server are in the documents, with a test where
  code changed.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every repository is created with `builder.readEnvironment()` (`JGitRepositoryOperations.java:467`), at `ba4dcea8`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read at ba4dcea8: JGitRepositoryOperations.java:467.
- OBSERVED: `LOST_RACE_MESSAGES` is one set of texts compared whole (`JGitRepositoryOperations.java:285`, `:1249-1252`), at `ba4dcea8`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read at ba4dcea8: JGitRepositoryOperations.java:285, :1249-1252.
- OBSERVED: `guardedTransport` is at `JGitRepositoryOperations.java:1603-1628` and is used by the clone (`:656`), the push (`:909`) and `fetchCommit` (`:1018`), at `ba4dcea8`.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: read at ba4dcea8: JGitRepositoryOperations.java:1603, :1622, :656, :909, :1018.
- OBSERVED: `JGitRepositoryOperations.java` and `RepositoryOperations.java` have no commit since `7169aa74`, so the lines of the report hold.
  - verdict: corroborated | checked_at: ba4dcea8 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: git log 7169aa74..ba4dcea8 of both files is empty.
- HYPOTHESIS: the Git variables of the environment can be left out without losing a setting an operation needs; confirm at `FileRepositoryBuilder.readEnvironment` of JGit 8.0.0.
  - verdict: unverifiable | checked_at: ba4dcea8 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: no JGit 8.0.0 source on the machine; the run settles it.
- HYPOTHESIS: JGit 8.0.0 checks the completeness of the graph on a fetch of a commit whose object it already holds; confirm at the fetch connection.
  - verdict: unverifiable | checked_at: ba4dcea8 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: no JGit 8.0.0 source on the machine; the run settles it.

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/doc/design.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `git-core/doc/extending.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/requirements/general.adoc`
- OBSERVED: `doc/quality-report/git-core-transport.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: none
- May run beside PLAN-34, which does not touch `git-core`; they share `AGENTS.md`.
- Overlaps with: PLAN-35 (`RepositoryReader`, the tests and documents of `git-core`); never beside it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-38-transport-holds-its-claims.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
