# PLAN-35: Exception handling — analyse what can go wrong, catch the specific exception, remove every broad catch

epic: libraries-initial-implementation
workstream: WS-07

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Apply the owner's rule of 2026-12-07, verbatim: **"Catching / throwing a throwable / Exception / RuntimeException is always a
bug if not in framework code. The plan needs to understand what can go wrong and document the corresponding exception."**
(The owner's answer to the handle-open question on the fourth `java:S1181` suppression, which the owner rejected together with
catching `RuntimeException`; "make it a single plan".)

For every broad catch (`catch` of `Throwable`, `Exception`, `RuntimeException` or `Error`, alone or in a multi-catch) and
every broad `throws`/`throw` (`throws Exception`, `throws Throwable`, `throw new RuntimeException`) in the main sources of
the six modules, the plan:

1. **Understands what can go wrong.** It reads the called code — this repository's, JGit 7.8.1, the JDK, `snakeyaml-engine`,
   `dev.harrel:json-schema`, `cui-http` 3.2, or the contract of an extension interface the application implements — and
   lists the exceptions the call can actually throw, each with its cause and the source it was checked against (CLAUDE.md:
   a JGit claim names the version checked).
2. **Decides per exception.** An exception that stands for an expected outcome (an unreadable object, a malformed input, a
   refused transport, an I/O failure) is caught **by its specific type** and returned as the result the module defines for
   it (AGENTS.md: "Expected outcomes are returned as results"). Every other exception is a bug and **propagates**, uncaught
   and unwrapped. Wrapping into `RuntimeException`/`IllegalStateException` to escape a checked signature is a broad throw
   and is removed the same way.
3. **Documents it.** The `@throws` of the method or interface names each exception that propagates by design; the Javadoc
   of every extension interface (`IdentityVerifier`, `Attestation`, `SaveStep`, `CommitListener`, `IndexContributor`,
   `AnchorProvider`, `SigningKeySource`, `Codec`, `CatalogResolver`, `PersonDirectory`, and any other the analysis finds)
   states what an implementation may throw and what the library does with it; the module design document gets a section
   "Failure analysis" listing every former broad catch site, what can go wrong there and how it is handled now.

**Framework code.** The rule exempts framework code. Whether a site is framework code is **the owner's decision, never the
plan's**: the plan lists the candidates with its reasoning and asks once, at refine, through the question tool. Candidates
the orchestrator saw: the two scheduled runners of `CloneSchedules` (on the caller's `ScheduledExecutorService` an escaping
exception silently ends every later run), the listener dispatch of `ListenerDispatch`/`StoreEvents` (a listener runs after
the push, so the save has already happened), and the JUnit extension `LocalRepositoryExtension` of `git-testing`. Until the
owner answers, none of them is exempt.

## Deliverables

1. **The rule, the inventory and the contracts of the extension points.** `AGENTS.md` § Conventions gets the owner's rule
   in the owner's words (one bullet, beside "Expected outcomes are returned as results"). The plan's inventory (every site below,
   re-read at its own base, plus any the plan finds that this spec missed — the grep it ran is named) is recorded in the PR
   body. The framework-code question is asked here. The Javadoc of every extension interface states what an implementation
   may throw and the library's behaviour; the requirements that promise isolation of a callback (`git-store.adoc` GDR-STORE-10
   "A failing listener must not fail the save, release or fetch that triggered it; a `VirtualMachineError` propagates";
   `general.adoc` 200-201, an attestation that throws ends the save as `attestation: <class name>`; and every other the plan
   finds) are put to the owner with the proposed wording — a requirement changes only on the owner's word.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer
2. **`git-core` and `git-testing`.** `JGitWorktreeOperations` 218, 224, 399, 510, 835 (`IOException | RuntimeException`):
   which JGit unchecked exceptions (`JGitInternalException`, `RevisionSyntaxException`, `LargeObjectException`, the
   `GitAPIException` family is checked) each JGit call can raise, checked against JGit 7.8.1; `LocalRepositoryExtension`
   158, 184, 226 (subject to the framework-code answer).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **`git-store`, the callbacks and the schedules.** `StoreEvents` 242 (`rethrowIfFatal` and the isolation rule it owns),
   `ListenerDispatch` 313, `CloneSchedules` 159 and 254, `AnchorEngine` 313 and 333, `ExplicitSave` 511 (the save step),
   `StoreIndex` 604 (the contributors), `IdentityTrailers` 162 and 166 (the attestation, with the `S2583` null check),
   `StoreProviders` 297 (`RuntimeException | LinkageError` of `ServiceLoader`; `ServiceConfigurationError` is the documented
   one). The `java:S1181` suppressions and `// NOSONAR` comments of these sites go with the broad catches.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. **`git-store`, signing and verification.** `SourceSigner` 100 and `CommitSignatures` 102 (the signing key source),
   `SignatureVerification` 236 (`IOException | RuntimeException`), `AnchorVerification` 266 and 370 (the anchor provider's
   verification).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **`git-forms` and `git-timestamp`.** `TransitionRunner` 319 and 322 (the `IdentityVerifier`, the fourth suppression of
   PLAN-28), `TransitionSave` 189, `UnchangedSave` 86, `SchemaValidator` 211 (what `dev.harrel:json-schema` 1.9.1 throws,
   read from its source; a `StackOverflowError` is never caught — the parse-time bound of HO-9 prevents it);
   `TimeStampTokens` 511 (`CertificateParsingException | RuntimeException`: what the JDK `X509Certificate` accessors throw). Also, on the owner's word of 2026-12-07 (HO-21): Sonar `java:S2143` (key `AaIN1JmnF1H5L5GKrffy`) is suppressed in code with `@SuppressWarnings("java:S2143")` on the narrowest element holding the `Date` (`TimeStampTokens` 770, 807 at `cb00a8b`), with a comment naming `X509Certificate.checkValidity(Date)` and `PKIXParameters.setDate(Date)`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
6. **`git-directory`.** `Catalogs` 208 and 230, `GitPersonDirectory` 435 and 457 (the refresh through the `CommitListener`:
   what reading the tip and parsing YAML can throw; the stale marking stays the result for an expected failure),
   `CatalogSnapshot` 755.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer

Six deliverables sit at the split guard; the owner asked for one plan, so it is not split (recorded in `epic.md` Decisions,
HO-20).

## Standing Constraints

- **Tests.** For every site: a test that the specific expected exception becomes its documented result, and a test that an
  unexpected `RuntimeException` (a test double that throws one, built with EasyMock where the module has it — HO-12) now
  propagates. Tests that pin today's broad isolation (a callback throwing an arbitrary `RuntimeException` or `Error` and the
  save still succeeding) are changed to the new behaviour, each named in the PR body; none is deleted silently.
- **No new broad catch, no wrapper.** No `catch (Exception e)`, no helper that catches broadly and rethrows, no
  `throw new RuntimeException(e)` to leave a checked signature, no `@SuppressWarnings("java:S1181")`, no `// NOSONAR` for
  `S1181`/`S2221`/`S112`. A site the owner exempts as framework code keeps its catch with a comment naming the owner's
  decision and date.
- **What propagates is documented, not guessed.** An exception is called "can be thrown" only with its source (a JGit 7.8.1
  method's `throws` or source line, the JDK Javadoc, the library source); an exception nobody documents is not caught "to be
  safe".
- **Behaviour change is the point, and it is visible.** Every public method whose behaviour changes (an exception that used
  to be a result now propagates) is listed in the PR body with its old and new behaviour; the usage and extension guides of
  the module are updated in the same deliverable.
- **Requirements change only on the owner's word** (deliverable 1); the design documents follow the code.
- **Interplay with the 2026-12-07 decisions:** HO-11 (1) (`GitIdentity` returns a `GitResult` instead of
  `throws IOException`) and HO-11 (14) (a stage definition becomes a `MALFORMED` result) are **not** part of this plan —
  they go to the `git-core` and `git-forms` container plans — but nothing here may contradict them: a checked
  `IOException` caught by its type is exactly what the rule asks for.
- **No test verifies a document** (owner's decision of 2026-12-04).
- **Existing tools first, and no open-ended review**: when review rounds on one artifact still find new cases after the
  second round, the plan stops and puts ship, cut or redesign to the owner.
- Conventions of `AGENTS.md`; no dependency without the owner's approval (EasyMock in the four modules is approved, HO-12,
  but declaring it belongs to the container plans — this plan declares it only where a deliverable needs a throwing double
  and says so); do not touch `.github/project.yml`. Build through the canonical commands in `CLAUDE.md`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19).
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- A grep of the main sources for a broad catch or broad throw (the same expression the plan named in deliverable 1) finds
  nothing but the sites the owner exempted as framework code, each with its comment; no `java:S1181` suppression is left.
- Every former site appears in its module's "Failure analysis" section with what can go wrong and how it is handled, and
  every extension interface's Javadoc states what an implementation may throw.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: 33 broad catch sites in main code at `cb00a8b` (grep for `catch` of `Throwable|Exception|RuntimeException|Error`,
  alone or in a multi-catch): `git-core` 5 (`JGitWorktreeOperations`), `git-testing` 3 (`LocalRepositoryExtension`),
  `git-store` 16 (`StoreEvents`, `ListenerDispatch`, `CloneSchedules` ×2, `AnchorEngine` ×2, `ExplicitSave`, `StoreIndex`,
  `IdentityTrailers`, `StoreProviders`, `SourceSigner`, `CommitSignatures`, `SignatureVerification`, `AnchorVerification` ×2),
  `git-forms` 4 (`TransitionRunner`, `TransitionSave`, `UnchangedSave`, `SchemaValidator`), `git-timestamp` 1
  (`TimeStampTokens`), `git-directory` 5 (`Catalogs` ×2, `GitPersonDirectory` ×2, `CatalogSnapshot`). The line numbers in
  the deliverables are those of `cb00a8b`.
- OBSERVED: `AGENTS.md` "Current state" states the isolation rule ("a listener, contributor, step or anchor provider
  isolates a `RuntimeException` and every `Error` but a `VirtualMachineError`, the two scheduled runners every `Throwable`")
  and "A `RuntimeException` of a third-party signing key source is isolated as `REFUSED`"; both sentences change with the code.
- OBSERVED: `doc/requirements/git-store.adoc` 129 (GDR-STORE-10) and `doc/requirements/general.adoc` 200-201 promise the
  isolation of a listener and of an attestation.
- HYPOTHESIS: most of the `RuntimeException` catches around JGit calls exist because JGit reports some read failures
  unchecked (for example `LargeObjectException`, `MissingObjectException` is checked); the analysis confirms or refutes it
  per call.
- HYPOTHESIS: 16 broad `throws`/`throw new RuntimeException|IllegalStateException` matches exist in main code at `cb00a8b`
  (a coarse grep, not classified); the plan classifies each — an `IllegalStateException` that signals a programming error of
  the caller is not a broad throw, one that wraps a checked exception is.

## Expected Surface

- OBSERVED: `git-core/src/main/java/de/cuioss/git/document/core/worktrees/JGitWorktreeOperations.java` and its tests
- OBSERVED: `git-testing/src/main/java/de/cuioss/git/document/testing/LocalRepositoryExtension.java`
- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/` (the 14 files named above, the extension interfaces) and its tests
- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/` (the 4 files named above, `IdentityVerifier`, `CatalogResolver`) and its tests
- OBSERVED: `git-timestamp/src/main/java/de/cuioss/git/document/timestamp/TimeStampTokens.java` and its tests
- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/` (`Catalogs`, `GitPersonDirectory`, `CatalogSnapshot`) and its tests
- HYPOTHESIS: each module's `doc/design.adoc`, `doc/usage.adoc`, `doc/extending.adoc`
- OBSERVED: `AGENTS.md`
- HYPOTHESIS: `doc/requirements/git-store.adoc`, `doc/requirements/general.adoc` (only on the owner's word)

## Dependencies and Sequencing

- Depends on: nothing staged; `main` at or after `cb00a8b`.
- Overlaps with: every module container plan of HO-5 and the documentation plan of HO-18 (none staged yet). It runs
  **alone and first**; the container plans are staged after it lands, on their own base.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-35-exception-handling.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
