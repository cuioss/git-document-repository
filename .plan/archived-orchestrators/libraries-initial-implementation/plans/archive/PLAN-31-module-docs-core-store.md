# PLAN-31: Module documentation — git-core, git-testing, git-store

epic: libraries-initial-implementation
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Give `git-core`, `git-testing` and `git-store` the module documentation the owner asked for on 2026-12-01 ("at least a README and a doc section:
specification, how to use, how to extend"): a `README.adoc` at the module root and, in `<module>/doc/`, the specification (design and behaviour, moved
there by PLAN-30), a **usage guide** and an **extension guide**. Written from the code as it is ("the implementation is the specification"): every
statement checked against the source, every code example the body of a test. **Held back from `next` until PLAN-30 has landed** (the layout and the
`<module>/doc/` files it creates).

## Deliverables

1. `git-core` (`git-core/README.adoc`, `git-core/doc/usage.adoc`, `git-core/doc/extending.adoc`): what the module is and what it deliberately is not
   (no working trees except the `worktrees` package, no domain terms), its coordinates and the dependencies a consumer receives (JGit, JSpecify,
   `cui-java-tools` only), the packages and their entry types (`RepositoryOperations`/`JGitRepositoryOperations`, `RemotePolicy` and `RefusingFS`,
   `InCoreWriter`/`TreeEdit`/`CommitMetadata`, `ReferenceUpdater`, `InCoreMerger`/`MergeResult`, `RepositoryReader`, `GitNotes`, `GitIdentity`, `GitResult`/
   `GitOutcome`, the `worktrees` package); how to open, clone, read, write and compare-and-swap with a short example for each; how a caller handles each
   `GitOutcome`; the limits an integrator must know (the JVM-wide `SystemReader` caveat of GDR-CORE-1, `READ_FILE_LIMIT_BYTES`, `LOST_RACE_MESSAGES`); the
   extension points (what a caller can supply: the remote policy, the commit metadata and signing, the tree operation) and what is NOT an extension point.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:java-core
   - Persona: documenter
2. `git-testing` (`git-testing/README.adoc`, `git-testing/doc/usage.adoc`, `git-testing/doc/extending.adoc`; the module has no `doc/` today): the three
   fixtures (`@LocalRepository`, `@InMemory`, `@Remote`), the generators (`GitGenerators`, `GitCredentialGenerator`, `DistinctTextGenerator`) and
   `@HermeticGitConfiguration`, with the test-scope coordinates and what a consumer's test needs (JUnit 5/6 extension registration, the class path versus
   module path note); how to write a test with each; how to add a fixture or generator and the rule that decides which tests carry the hermetic
   configuration (the hand-kept list the analysis found in `git-testing.adoc`).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:junit-core
   - Persona: documenter
3. `git-store` (`git-store/README.adoc`, `git-store/doc/usage.adoc`, `git-store/doc/extending.adoc`): the store as a whole (registry, configuration
   `StoreConfiguration.from` and its keys, `StoreWriter.open` and the collections, drafts, explicit save with lease and the per-attempt `SaveStep`, release
   with tag, draft expiry as a CALLER-driven call (not automatic), `StoreIndex` with `IndexContributor`, `fetch`/`fetchPeriodically`, `subscribe` and
   `CommitListener`, signing and the `Attestation`, anchoring and `anchor()`/`anchorPeriodically`, the verification main classes `VerifySignatures` and
   `VerifyAnchors`), the order in which an application wires them, how an application handles `StoreOutcome` and `StoreResult.PassedOn`, the
   isolation rule of callbacks and the in-process locks (what can deadlock: the `REFUSED` re-entry rules); the SPIs and how to implement each:
   `SigningKeySource` (the built-in `file`, a KMS or HSM source is the application's), `AnchorProvider` (the built-in `signed`; `rfc3161` lives in
   `git-timestamp`), `PersonDirectory` (the interface; the `git` provider lives in `git-directory`), `Codec`, `IndexContributor`, `SaveStep`,
   `CommitListener`, and the `ServiceLoader` versus candidate-instance selection of `StoreProviders.select` with its failure outcomes.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:java-core
   - Persona: documenter
4. The examples are true: every code block of the three guides is either the verbatim body of a named test (the way `KindConfigurationTest` carries the
   GDR-FORMS-1 example) or is not code (a configuration excerpt is checked by the test that parses it); the reference check of PLAN-30 is extended to the
   new documents (links, anchors, the `README.adoc` of each module).
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core
   - Persona: module-tester

## Standing Constraints

- Conventions of `AGENTS.md`; no behaviour change: a defect found while writing is reported (the PR body and the inbox message), not fixed here. This
  includes the open questions of the currency analysis (`GitIdentity` throwing `IOException`, the `PersonDirectory` author not read by `git-store`): the guides
  describe the code AS IT IS and name the gap in a note.
- Every statement about an external product, standard or law cites the source it was checked against; a JGit behaviour is checked against JGit 7.8.1
  source or documentation and the version named (CLAUDE.md).
- Documentation says what the code does: a guide never describes a planned feature in the present tense (the analysis found this for the directory;
  `git-store` documents `PersonDirectory` as an interface and points to `git-directory` for the `git` provider).
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION — the
  question tool names each finding key, the progress record records the selection as `operator-selected: {issue-key}: {reason}`, and the key is
  transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every remaining key
  operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head with the reference check green, and each of the three modules has `README.adoc`, `doc/usage.adoc` and
  `doc/extending.adoc` besides the specification PLAN-30 moved; every code example of the guides is traced to a test by name.
- The Sonar open-finding read at the head (open new-code issues plus security hotspots to review, and the rules left open) is `0` or every key is
  operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: no module has a `README.adoc` and `git-testing` has no `doc/` directory; the usage and extension knowledge sits in `AGENTS.md`'s "Current
  state" paragraph and in the specification documents (`ls <module>` at `a8a53a7`).
- OBSERVED: the extension points of `git-store` are the interfaces `SigningKeySource`, `AnchorProvider`, `PersonDirectory`, `Codec`, `IndexContributor`,
  `SaveStep` and `CommitListener`, selected through `StoreProviders.select` (`AGENTS.md` "Current state"; the `module-info.java` `uses` directives).
- HYPOTHESIS: the unit tests are a sufficient source for every example; where an example needs a fixture the guide shows the test's setup, not an invented one.

## Expected Surface

- HYPOTHESIS: `git-core/` (README, `doc/usage.adoc`, `doc/extending.adoc`, test references)
- HYPOTHESIS: `git-testing/` (README, `doc/`)
- HYPOTHESIS: `git-store/` (README, `doc/usage.adoc`, `doc/extending.adoc`)
- OBSERVED: `AGENTS.md`
- OBSERVED: `README.adoc`
- HYPOTHESIS: `doc/README.adoc` (links to the module documentation)

## Dependencies and Sequencing

- Depends on: PLAN-30 (the layout, `<module>/doc/specification.adoc`, the reference check) — strictly sequential — and therefore on PLAN-27 and PLAN-16.
- Overlaps with: PLAN-32 and PLAN-33 only on `AGENTS.md`, `README.adoc` and `doc/README.adoc`; disjoint from them by module and directory.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-31-module-docs-core-store.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
