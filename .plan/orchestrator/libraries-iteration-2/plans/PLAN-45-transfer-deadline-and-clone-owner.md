# PLAN-45: A transfer ends, and a clone of another account is not used unasked

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Two medium findings of the quality report, `doc/quality-report/security-boundary.adoc`: SEC-A-1 (a Git server that answers slowly
stops every save, finalize, fetch and opening of a repository, without a limit and without a log line) and SEC-A-2 (an existing clone
directory is used whoever made it). After this plan every transfer of `git-core` ends at a deadline and says so in the log, and
`git-core` does not use a clone or cache directory of another account unless the application allows it.

Of SEC-A-1 this plan fixes the part of `git-core`. The wait for the transport lock (`RepositoryGuard` of `git-store`) stays without a
limit of its own: it lies in the package PLAN-43 works in and is a later plan. Of SEC-A-2 the way to the token over
`http.sslVerify=false` is closed since #248 (CORE-A-7): every HTTPS connection verifies its certificate. What is left is a clone whose
content, configuration and later data belong to another account.

## Deliverables

1. **One deadline for a whole transfer** (SEC-A-1). `TRANSPORT_TIMEOUT_SECONDS` bounds the connect and each read, so a server that
   sends one octet per second is never cut off. The fetch of a clone, `fetch`, `push` and `fetchCommit` get one deadline from the start
   of the transfer to its end, beside the timeout per read. A transfer the deadline ends is `UNREACHABLE` with a detail that names the
   deadline and the remote as today's details do, and is logged once as a WARN of `GitCoreLogMessages`. It leaves what a transfer that
   fails today leaves: no half clone at the target, no staging directory, no pin of an incomplete commit. A push the deadline ends may
   have reached the server; the caller sees what it sees today when the connection breaks at that moment. The report proposes the checked
   connection factory as the place; `TimestampTransport` of `git-timestamp` has a deadline as a model.
   **Question to the owner, before the code:** the length, and whether the first clone gets a longer one. Recommended: a compiled
   constant of 10 minutes for `fetch`, `push` and `fetchCommit` and 60 minutes for the fetch of a clone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **A clone or cache directory of another account is refused** (SEC-A-2). `cloneIfMissing`, `initCache` and `fetchCommit` open an
   existing directory without looking at its owner. An existing, not empty directory that belongs to another account than the one of the
   process, or that others may write to, is `REFUSED_BY_POLICY` before its configuration is read, with a detail that names the path and
   the rule and no account. The directory another attempt published first (`cloneIfMissing` after `publish`) goes through the same check.
   The application can allow it when it creates `JGitRepositoryOperations`, because on a container platform the account can change with
   a restart; the default refuses. `StoreWriter.open` takes the operations from the application, so `git-store` needs no code.
   **Question to the owner, together with the one above:** refuse with this exception (recommended), or document the duty only.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
3. **Documents.** GDR-CORE-7 and GDR-CORE-8 with their design sections, the Javadoc of `RepositoryOperations` and
   `JGitRepositoryOperations`, the usage and extending guides of `git-core`, `AGENTS.md`. `git-store/doc/usage.adoc` says at the bare
   clone directory which account owns it and its parent directory and that nobody else may write there, and in its limits that the wait
   for the transport lock has no limit of its own while each transfer has one. The `*Fixed:*` lines of SEC-A-1 and SEC-A-2 name what is
   left, and the two open questions in `doc/quality-report/README.adoc` are answered there.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- The repository's guarantees get stricter, never weaker: the timeout per read, the remote policy and the certificate check stay.
- Each fix starts with a test that asserts the right behaviour and fails before the fix.
- A test of the deadline does not wait for the compiled value: the deadline is given to a package-private constructor, as
  `TimestampTransport` does.
- No source or test outside `git-core` is changed. When a changed contract of `git-core` seems to require one, that is a question to the
  owner: PLAN-43 runs in `git-store` and `git-forms`, PLAN-44 in `git-directory`.
- Claims about JGit are checked against its source; name the version checked.
- **GDR-NFR-3 is the measure:** a detail names a position, a key, a path the caller gave or a rule, never a credential.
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
- A test runs a fetch against a server that keeps sending slowly, faster than the timeout per read: it ends `UNREACHABLE` at the deadline
  and one WARN is logged. It fails at `458e3c72`.
- The same for a push, for the fetch of a clone and for `fetchCommit`. After the clone neither the target nor a staging directory exists;
  after `fetchCommit` the commit has no pin.
- A test shows that a transfer that ends before the deadline is not touched, and that no thread or connection of an ended one is left.
- A test opens an existing clone and an existing cache that others may write to: `REFUSED_BY_POLICY`, and with the exception `OK`.
- The check of another owner is tested without a second account of the host, through a package-private seam that gives the owner.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: every transfer sets the timeout per connect and read only, 60 seconds (`JGitRepositoryOperations.java:164`, `:701`, `:831`, `:959`, `:1115`), at `458e3c72`.
  - verdict: corroborated | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 458e3c72: JGitRepositoryOperations.java:164, :701, :831, :959, :1115; no other bound
- OBSERVED: `cloneIfMissing` opens an existing directory that is a bare repository without a look at its owner or permissions (`JGitRepositoryOperations.java:412-419`, `:674-682`), `initCache` too (`:992-999`), at `458e3c72`.
  - verdict: corroborated | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at 458e3c72: JGitRepositoryOperations.java:412-419, :674-682, :992-999
- OBSERVED: the application creates the `RepositoryOperations` and passes them to the writer (`CloneOpening.java:177`, `:193`); no main source of the libraries creates `JGitRepositoryOperations`, at `458e3c72`.
  - verdict: corroborated | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: git grep at 458e3c72: no new JGitRepositoryOperations( in any src/main; CloneOpening.java:177, :193
- HYPOTHESIS: a connection factory around the one of JGit can end a transfer between two reads, for the request as for the reply, so the end is late by one timeout per read at most.
  - verdict: unverifiable | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: design of the run, against the JGit source
- HYPOTHESIS: a save whose push the deadline ends is handled by `git-store` as a push whose connection broke; read it, do not assume it.
  - verdict: unverifiable | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read by the run in ExplicitSave and SaveAttempt
- HYPOTHESIS: owner and permissions can be read through `java.nio.file.attribute` on every platform the libraries support; name what holds where a file system has no POSIX view.
  - verdict: unverifiable | checked_at: 458e3c72 | by: libraries-iteration-2/next | rescoped: n/a | evidence: depends on the platform, settled by the run

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/JGitRepositoryOperations.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java`
- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/GitCoreLogMessages.java`
- OBSERVED: `git-core/src/test/java/de/cuioss/git/document/core/`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-store/doc/usage.adoc`
- OBSERVED: `doc/requirements/git-core.adoc`
- OBSERVED: `doc/quality-report/security-boundary.adoc`
- OBSERVED: `doc/quality-report/README.adoc`
- OBSERVED: `AGENTS.md`

New package-private classes beside `JGitRepositoryOperations` are expected.

## Dependencies and Sequencing

- Depends on: PLAN-35, PLAN-38
- Beside PLAN-43 it shares text files only: `AGENTS.md`, `doc/requirements/git-core.adoc` (PLAN-43 changes GDR-CORE-15, this plan
  GDR-CORE-7 and GDR-CORE-8), `git-store/doc/usage.adoc` and `doc/quality-report/README.adoc`. Beside PLAN-44 it shares `AGENTS.md`.
- Left for a later plan, after PLAN-43: a limit for the wait for the transport lock of `git-store`.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-45-transfer-deadline-and-clone-owner.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
