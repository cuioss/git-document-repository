# PLAN-34: Module documentation — README, usage guide and extension guide for all six modules

epic: libraries-initial-implementation
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Give every module the module documentation the owner asked for on 2026-12-01 ("at least a README and a doc section: specification, how to use, how to extend"):
a `README.adoc` at the module root and, in `<module>/doc/`, the specification (design and behaviour, moved there by PLAN-30), a **usage guide** and an
**extension guide**. Written from the code as it is ("the implementation is the specification"): every statement checked against the source, every code example
the body of a test, and nothing planned described in the present tense. This plan replaces the two staged plans PLAN-31 (`git-core`, `git-testing`,
`git-store`) and PLAN-32 (`git-forms`, `git-timestamp`, `git-directory`), which the owner had merged on 2026-12-01: the six modules are the same job done six times
to one template, one reviewer reads the six guides against each other for a consistent shape, and two plans would have overlapped on `AGENTS.md`,
`README.adoc` and `doc/README.adoc`. The seven deliverables are above the six that presumptively split a plan; the rationale is recorded here and in `epic.md`
Decisions. The three modules whose behaviour was still moving (`git-forms` with PLAN-27, `git-directory` with PLAN-16) are described as they are when this
plan starts. **Held back from `next` until PLAN-30 has landed** (the layout and the `<module>/doc/` files it creates), and therefore until PLAN-27 and PLAN-16 have landed.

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
4. `git-forms` (`git-forms/README.adoc`, `git-forms/doc/usage.adoc`, `git-forms/doc/extending.adoc`): a kind of document from `kinds.yaml` to a saved,
   transitioned and released document, in the order an application meets it: `KindConfiguration` and `Kind`, the schema (`FormSchema`, the
   accepted subset of Draft 2020-12, `gdr-split`, `gdr-link`), data layout and the YAML codec, the generated output with `DocumentTemplate` and `OutputCheck`
   (and the CI main class `VerifyOutput`), the `Workflow` with its transitions and mechanisms, stages if PLAN-27 has landed, `Deadlines`, identity verification
   (`IdentityVerifier`, `VerificationRequest`, `IDENTITY_NOT_VERIFIED`), typed links (`TypedLink`, `LinkTargets`, `CatalogResolver`), `RunningNumbers`, and
   `DocumentTransitions` with its sealed `Result`; how an application handles each `FormsOutcome`; what the schema subset refuses and why; how to write a kind,
   a workflow and a template (a worked example from the test fixtures); the extension points: `IdentityVerifier`, `CatalogResolver`, the `IndexContributor` of the
   deadlines, the codec, and what is NOT one.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:java-core
   - Persona: documenter
5. `git-timestamp` (`git-timestamp/README.adoc`, `git-timestamp/doc/usage.adoc`, `git-timestamp/doc/extending.adoc`): what the RFC 3161 provider does and does not
   (the section `timestamp` of the shared configuration, `Rfc3161AnchorProvider.from`, the unconfigured `ServiceLoader` instance that never reaches the network,
   `timestamp.url`, `timestamp.trust`, `timestamp.credentials`), the trust model (PKIX to `timestamp.trust`, no revocation checking, the algorithms and the
   unsupported RSASSA-PSS), how an application passes the instance to `StoreProviders.select`, how a token is verified and what each failure means, and how to
   run against an authority (the in-process test authority). The extension guide says what a second `AnchorProvider` has to do and refers to `git-store` for the SPI.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:java-security
   - Persona: documenter
6. `git-directory` (`git-directory/README.adoc`, `git-directory/doc/usage.adoc`, `git-directory/doc/extending.adoc`): the catalogs and the person directory `git`
   (configuration keys `directory.repository`, `directory.persons.repository`, `directory.catalogs`, and `directory.confirmation-interval` once PLAN-16 has landed),
   `Catalogs` as `CatalogResolver`, `GitPersonDirectory` and how it attaches to a writer and its clone and refreshes after each delivered commit of `main`
   (the attach does not check that the repository passed is the writer's own bare clone: that is the caller's obligation, PLAN-16's finding to `git-store`),
   the layout of `catalog/`, `persons/` and `erasures.yaml`, the subject hash and the pseudonym, the resolution of a reference and of a pseudonym
   including a former member, the lifecycle operations PLAN-16 added (first login, bind, prefilled entries, confirmation, erasure) and the server-side
   protection of `main` the module requires; the extension points (an application catalog and its schema, another `PersonDirectory` provider). A
   planned operation is not described in the present tense. The guide states what the application owes (PLAN-16's findings): it drops a held pseudonym (the ceiling of 10,000 held in
   memory ends as a `REFUSED` result), passes the writer's own clone to `attach`, initialises `erasures.yaml` as a block sequence (a flow `[]` is read but refuses every erasure), and
   keeps the one `main` protection the module requires; and that a failed refresh marks the instance stale until the store delivers a later commit of `main`.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:java-core
   - Persona: documenter
7. The examples are true, for all six modules: every code block of the six guides is either the verbatim body of a named test (the way `KindConfigurationTest`
   carries the GDR-FORMS-1 example) or is not code (a configuration excerpt is checked by the test that parses it); the reference check of PLAN-30 is extended to
   the new documents (links, anchors, a `README.adoc` and a `doc/` directory in every module).
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core
   - Persona: module-tester

## Standing Constraints

- Conventions of `AGENTS.md`; no behaviour change: a defect found while writing is reported (the PR body and the inbox message), not fixed here. This
  includes the open questions of the currency analysis (`GitIdentity` throwing `IOException`, the `PersonDirectory` author not read by `git-store`): the guides
  describe the code AS IT IS and name the gap in a note.
- Every statement about an external product, standard or law cites the source it was checked against (RFC 3161 and the other citations `git-timestamp`'s
  specification carries keep theirs); a JGit behaviour is checked against JGit 7.8.1 source or documentation and the version named (CLAUDE.md).
- Documentation says what the code does: a guide never describes a planned feature in the present tense (the analysis found this for the directory;
  `git-store` documents `PersonDirectory` as an interface and points to `git-directory` for the `git` provider).
- Secrets (GDR-NFR-3): no example contains a token, password, key material, subject of a person, e-mail address or person name; the examples use the
  generators of `git-testing`.
- The six modules are written to one template (the same section order in the README, the usage guide and the extension guide), so a reader who knows one finds
  the same parts in the others; a part a module does not have is stated, not omitted.
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION — the
  question tool names each finding key, the progress record records the selection as `operator-selected: {issue-key}: {reason}`, and the key is
  transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every remaining key
  operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head with the reference check green, and each of the six modules has `README.adoc`, `doc/usage.adoc` and
  `doc/extending.adoc` besides the specification PLAN-30 moved; every code example of the guides is traced to a test by name.
- The Sonar open-finding read at the head (open new-code issues plus security hotspots to review, and the rules left open) is `0` or every key is
  operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: no module has a `README.adoc`; `git-testing` has no `doc/` directory and the other five hold only `doc/LogMessages.adoc`; the usage and extension
  knowledge sits in `AGENTS.md`'s "Current state" paragraph and in the specification documents (`ls <module>` at `a8a53a7`).
  - verdict: corroborated | checked_at: 2036ac3d3e19c24d9715dc2e629e1e81aa0bb081 | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 2036ac3: no module has README.adoc; git-testing has no doc/; the other five hold only doc/LogMessages.adoc
- OBSERVED: the extension points of `git-store` are the interfaces `SigningKeySource`, `AnchorProvider`, `PersonDirectory`, `Codec`, `IndexContributor`,
  `SaveStep` and `CommitListener`, selected through `StoreProviders.select` (`AGENTS.md` "Current state"; the `module-info.java` `uses` directives).
  - verdict: corroborated | checked_at: 2036ac3d3e19c24d9715dc2e629e1e81aa0bb081 | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 2036ac3: git-store module-info.java 59-61 uses SigningKeySource, AnchorProvider and PersonDirectory; Codec, IndexContributor, SaveStep and CommitListener are interfaces passed to StoreWriter (AGENTS.md Current state)
- OBSERVED: the `git` provider of `git-directory` and the `rfc3161` provider of `git-timestamp` are found through `ServiceLoader` as an UNCONFIGURED instance
  that cannot attach or reach the network; an application passes its own configured instance as a candidate to `StoreProviders.select`
  (`git-directory.adoc` 102-109 after PLAN-16 and `git-timestamp.adoc` 105-108, re-read at `2036ac3`) — a guide that says the provider is "found by configuration"
  alone is wrong. PLAN-16 added `META-INF/services/de.cuioss.git.document.store.PersonDirectory` beside the `provides` directive (the operator's decision recorded in
  `git-directory.adoc` 102-109), so the class path finds the unconfigured `GitPersonDirectory` (`ServiceLookupTest`); the module-path lookup has no test.
  - verdict: corroborated | checked_at: 2036ac3d3e19c24d9715dc2e629e1e81aa0bb081 | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 2036ac3 by the leaf: GitPersonDirectory attach REFUSED NOT_CONFIGURED for the ServiceLoader instance (395-399), the services file and module-info provides name the same class (ServiceLookupTest); git-directory.adoc 102-109
- OBSERVED: the first login of `git-directory` is reachable only through the concrete `GitPersonDirectory` (`login`, `pseudonym`, `unbound`, `create`, `bind` with six arguments, `drop`),
  with the outcomes `ENTRY_REQUIRED` and `NOT_BINDABLE` of `DirectoryOutcome`; the interface methods `save`, `saveUnbound`, `bind` and `erase` of `PersonDirectory` answer
  `StoreOutcome.REFUSED` naming the attested methods (`GitPersonDirectory` 855-857, 874-889, 1024-1026), so a consumer holding only the interface from `StoreProviders.select` cannot reach
  it; the requirement GDR-DIR-3 was rewritten by PLAN-16 to match (`git-directory.adoc` 236-256), re-read at `2036ac3`.
  - verdict: corroborated | checked_at: 2036ac3d3e19c24d9715dc2e629e1e81aa0bb081 | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 2036ac3 by the leaf and the orchestrator: GitPersonDirectory 874-889 login ENTRY_REQUIRED, 1024-1026 NOT_BINDABLE, 855-857 interface methods REFUSED; git-directory.adoc 236-256
- HYPOTHESIS: the unit tests are a sufficient source for every example; where an example needs a fixture the guide shows the test's setup, not an invented one.
- HYPOTHESIS: PLAN-27 and PLAN-16 have landed when this plan starts; their landing reports (`landings/PLAN-27.md`, `landings/PLAN-16.md`) are read at the outline
  and name what the guides may describe.

## Expected Surface

- HYPOTHESIS: `git-core/` (README, `doc/usage.adoc`, `doc/extending.adoc`, test references)
- HYPOTHESIS: `git-testing/` (README, `doc/`)
- HYPOTHESIS: `git-store/` (README, `doc/usage.adoc`, `doc/extending.adoc`)
- HYPOTHESIS: `git-forms/` (README, `doc/usage.adoc`, `doc/extending.adoc`)
- HYPOTHESIS: `git-timestamp/` (README, `doc/`)
- HYPOTHESIS: `git-directory/` (README, `doc/`)
- OBSERVED: `AGENTS.md`
- OBSERVED: `README.adoc`
- HYPOTHESIS: `doc/README.adoc` (links to the module documentation)

## Dependencies and Sequencing

- Depends on: PLAN-30 (the layout, `<module>/doc/specification.adoc`, the reference check) — strictly sequential — and therefore on PLAN-27 and PLAN-16, whose behaviour the guides describe.
- Overlaps with: PLAN-33 only on `doc/README.adoc`; disjoint from it by directory.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-34-module-docs.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
