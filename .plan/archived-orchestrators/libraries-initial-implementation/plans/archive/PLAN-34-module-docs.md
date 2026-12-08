# PLAN-34: Module documentation — README, usage guide and extension guide for all six modules

epic: libraries-initial-implementation
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Give every module the module documentation the owner asked for on 2026-12-01 ("at least a README and a doc section: specification, how to use, how to extend"):
a `README.adoc` at the module root and, in `<module>/doc/`, the design document (`design.adoc`, moved there by PLAN-30, which also left a short index
`README.adoc` of 9 to 12 lines in every module; this plan extends it), a **usage guide** and an **extension guide**. Written from the code as it is ("the implementation is the specification"): every statement checked against the source by reading, every code example
taken from the code or an existing test, and nothing planned described in the present tense. **No unit test verifies a document** (owner's decision of 2026-12-04,
PR #105 `f1e4e9f`; see Standing Constraints). This plan replaces the two staged plans PLAN-31 (`git-core`, `git-testing`,
`git-store`) and PLAN-32 (`git-forms`, `git-timestamp`, `git-directory`), which the owner had merged on 2026-12-01: the six modules are the same job done six times
to one template, one reviewer reads the six guides against each other for a consistent shape, and two plans would have overlapped on `AGENTS.md`,
`README.adoc` and `doc/README.adoc`. The six deliverables sit at the split guard; the seventh deliverable (every example the body of a named test, and an extension of
PLAN-30's reference check) was removed on the owner's word of 2026-12-04. The three modules whose behaviour was still moving (`git-forms` with PLAN-27, `git-directory` with PLAN-16) are described as they are when this
plan starts. **PLAN-30 has landed (PR #104, 2026-12-04), and with it PLAN-27 and PLAN-16; held back from `next` until the operator runs the emitted command.**

## Deliverables

1. `git-core` (`git-core/README.adoc`, `git-core/doc/usage.adoc`, `git-core/doc/extending.adoc`): what the module is and what it deliberately is not
   (no working trees except the `worktrees` package, no domain terms), its coordinates and the dependencies a consumer receives (JGit, JSpecify,
   `cui-java-tools` only), the packages and their entry types (`RepositoryOperations`/`JGitRepositoryOperations`, `RemotePolicy` and `RefusingFS`,
   `InCoreWriter`/`TreeEdit`/`CommitMetadata`, `ReferenceUpdater`, `InCoreMerger`/`MergeResult`, `RepositoryReader`, `GitNotes`, `GitIdentity`, `GitResult`/
   `GitOutcome`, the `worktrees` package); how to open, clone, read, write and compare-and-swap with a short example for each; how a caller handles each
   `GitOutcome`; the limits an integrator must know (the JVM-wide `SystemReader` caveat of GDR-CORE-1, `READ_FILE_LIMIT_BYTES`, the recognised set of lost-race wordings of GDR-CORE-8, whose constant `LOST_RACE_MESSAGES` is package-private again since PR #105); the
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

## Standing Constraints

- **No test verifies a document** (owner's decision of 2026-12-04, PR #105: such tests are too unstable and cost more than they benefit). This plan adds, requires,
  assumes and extends NO unit test, helper, script, build step or CI integration that reads or checks an AsciiDoc or Markdown file, and no test that mirrors a
  guide's example. The review lesson "a rule that a spec states needs a test that fails when the rule is removed" does not apply to documentation, and "a document that a
  test reads is moved with its test" is obsolete. A review finding that asks for such a test is answered with this decision, not implemented.
- Examples are checked by reading them against the code and the existing tests; the PR body names the source of each. Links are checked once at the head with the
  existing skill `pm-documents:ref-asciidoc` (it verifies `xref:`, `<<>>` and relative `link:` references and generated section ids; not image targets, not Markdown),
  run by the plan during its own work and never wired into the build.
- No file under `*/src/test/` is added or changed for documentation; the only edits to test sources are comment wordings named in the Claim Labels.
- **Existing tools first, and no open-ended review** (the lesson of PLAN-30, which spent most of 144M tokens and 39 hours on a checker that duplicated a configured skill): before writing
  any code that checks or generates something, the plan compares it with the configured skills and tools, states the overlap and asks the owner. When review rounds on
  one artifact still find new cases after the second round, the plan stops and puts ship, cut or redesign to the owner; it does not take another fix round on its own.

- Conventions of `AGENTS.md`; no behaviour change: a defect found while writing is reported (the PR body and the inbox message), not fixed here. This
  includes the open questions of the currency analysis (`GitIdentity` throwing `IOException`, the `PersonDirectory` author not read by `git-store`): the guides
  describe the code AS IT IS and name the gap in a note.
- Every statement about an external product, standard or law cites the source it was checked against (RFC 3161 and the other citations `git-timestamp`'s
  design document carries keep theirs); a JGit behaviour is checked against JGit 7.8.1 source or documentation and the version named (CLAUDE.md), and the
  JGit citations PLAN-30 moved into each module's `doc/design.adoc` are re-checked against 7.8.1 by that module's deliverable.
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

- `verify` passes at the plan's head, and each of the six modules has `README.adoc`, `doc/usage.adoc` and `doc/extending.adoc` besides the `design.adoc` PLAN-30
  moved; the PR body names the source of every code example, and one run of `pm-documents:ref-asciidoc` over `doc/`, the six modules and `README.adoc` at the head
  reports no broken link (the run is quoted; it is not a test).
- The Sonar open-finding read at the head (open new-code issues plus security hotspots to review, and the rules left open) is `0` or every key is
  operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: since PLAN-30 every module has a short index `README.adoc` (9 to 12 lines) and `doc/design.adoc`; no module has `doc/usage.adoc` or
  `doc/extending.adoc`; the usage and extension knowledge sits in `AGENTS.md`'s "Current state" paragraph and in the design documents (`ls <module>`
  and `wc -l` at `bd259b2`).
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 4fc605b: the six modules have README.adoc and doc/design.adoc; none has doc/usage.adoc or doc/extending.adoc
- OBSERVED: the extension points of `git-store` are the interfaces `SigningKeySource`, `AnchorProvider`, `PersonDirectory`, `Codec`, `IndexContributor`,
  `SaveStep` and `CommitListener`, selected through `StoreProviders.select` (`AGENTS.md` "Current state"; the `module-info.java` `uses` directives).
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 4fc605b: git-store module-info has its three uses directives
- OBSERVED: the `git` provider of `git-directory` and the `rfc3161` provider of `git-timestamp` are found through `ServiceLoader` as an UNCONFIGURED instance
  that cannot attach or reach the network; an application passes its own configured instance as a candidate to `StoreProviders.select`
  (`git-directory/doc/design.adoc` 106 ff. and `git-timestamp/doc/design.adoc` 104 ff., re-read at `bd259b2`) — a guide that says the provider is "found by configuration"
  alone is wrong. PLAN-16 added `META-INF/services/de.cuioss.git.document.store.PersonDirectory` beside the `provides` directive (the operator's decision recorded in
  `git-directory/doc/design.adoc`), so the class path finds the unconfigured `GitPersonDirectory` (`ServiceLookupTest`); the module-path lookup has no test.
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 4fc605b: git-directory/doc/design.adoc 106 and git-timestamp/doc/design.adoc 104 describe the unconfigured ServiceLoader instances
- OBSERVED: the first login of `git-directory` is reachable only through the concrete `GitPersonDirectory` (`login`, `pseudonym`, `unbound`, `create`, `bind` with six arguments, `drop`),
  with the outcomes `ENTRY_REQUIRED` and `NOT_BINDABLE` of `DirectoryOutcome`; the interface methods `save`, `saveUnbound`, `bind` and `erase` of `PersonDirectory` answer
  `StoreOutcome.REFUSED` naming the attested methods (`GitPersonDirectory` 855-857, 874-889, 1024-1026), so a consumer holding only the interface from `StoreProviders.select` cannot reach
  it; the requirement GDR-DIR-3 was rewritten by PLAN-16 to match (now `doc/requirements/git-directory.adoc` § GDR-DIR-3, line 45 ff.).
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 4fc605b: doc/requirements/git-directory.adoc GDR-DIR-3 at line 45; no main source of git-directory changed since bd259b2 but for comments and tests
- OBSERVED: the documentation defects PLAN-30's review left for later, each fixed by the deliverable of the module it names (PR #104 body, "Found by the code review
  and left for later", and `landings/PLAN-30.md`): links in a module design that target a requirement anchor for a fact only a design states; citations of a requirement
  that no longer holds the cited text; outdated passages of the designs (superseded behaviour; the `git-store` design words existing non-functional tests as planned; the
  `git-testing` design names `git-core` as a consumer that tests on the module path); the two native-image sections of the `git-timestamp` design that refer to each other;
  the `git-timestamp` log catalogue entry `GIT_TIMESTAMP-101` omitting the refusal under `javax.net.debug`; the `git-core` `readFile` bound described without the delta-base
  limit; the `git-store` design introduction and § GDR-STORE-19 naming the person directory interface as implemented without the open defect of the requirement's
  `NOTE:`; Javadoc and test messages that still speak of a "specification" (`StoreConfiguration`, `Workflow` 53 and 141, `KindConfigurationTest`, `WorkflowTest`); the
  Javadoc of `SignatureVerificationOversizedTest` and `SignatureVerification.read` not naming the delta-base case.
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: the left-for-later list is PR 104's own; PR 105 to 107 changed the documents it names only for the removed tests, ArchUnit and a managed version; the plan re-reads each item
- HYPOTHESIS: the code and the existing unit tests are a sufficient source for every example; where an example needs a fixture the guide shows an existing test's setup, not an invented one.
- HYPOTHESIS: PLAN-27 and PLAN-16 have landed when this plan starts; their landing reports (`landings/PLAN-27.md`, `landings/PLAN-16.md`) are read at the outline
  and name what the guides may describe.

## Expected Surface

- HYPOTHESIS: `git-core/` (the module README, usage and extension guides, design corrections)
- HYPOTHESIS: `git-testing/` (the module README, guides and design corrections)
- HYPOTHESIS: `git-store/` (the module README, guides, design corrections and Javadoc)
- HYPOTHESIS: `git-forms/` (the module README, guides, design corrections and Javadoc)
- HYPOTHESIS: `git-timestamp/` (the module README, guides, design and log catalogue corrections)
- HYPOTHESIS: `git-directory/` (the module README, guides and design corrections)
- OBSERVED: `AGENTS.md`
- OBSERVED: `README.adoc`
- HYPOTHESIS: `doc/README.adoc` (links to the module documentation)

## Dependencies and Sequencing

- Depends on: PLAN-30 (**shipped, PR #104 `bd259b2`, `landings/PLAN-30.md`**: the layout, `<module>/doc/design.adoc`, the module `README.adoc` files; its reference check and every other test that verified a document were removed by PR #105 `f1e4e9f` and must not come back) and through it PLAN-27 and PLAN-16, whose behaviour the guides describe.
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
