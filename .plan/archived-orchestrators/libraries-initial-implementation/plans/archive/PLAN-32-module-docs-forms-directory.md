# PLAN-32: Module documentation — git-forms, git-timestamp, git-directory

epic: libraries-initial-implementation
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Give `git-forms`, `git-timestamp` and `git-directory` the module documentation the owner asked for on 2026-12-01: a `README.adoc` at the module root and, in
`<module>/doc/`, the specification (moved there by PLAN-30), a **usage guide** and an **extension guide**, written from the code as it is and with every
code example the body of a test. The three modules are the ones whose behaviour is still moving (PLAN-27 adds stages to `git-forms`, PLAN-16 completes
`git-directory`), so this plan describes what has landed by then and names nothing planned in the present tense. **Held back from `next` until PLAN-30 has
landed.**

## Deliverables

1. `git-forms` (`git-forms/README.adoc`, `git-forms/doc/usage.adoc`, `git-forms/doc/extending.adoc`): a kind of document from `kinds.yaml` to a saved,
   transitioned and released document, in the order an application meets it: `KindConfiguration` and `Kind`, the schema (`FormSchema`, the
   accepted subset of Draft 2020-12, `gdr-split`, `gdr-link`), data layout and the YAML codec, the generated output with `DocumentTemplate` and `OutputCheck`
   (and the CI main class `VerifyOutput`), the `Workflow` with its transitions and mechanisms, stages if PLAN-27 has landed, `Deadlines`, identity verification
   (`IdentityVerifier`, `VerificationRequest`, `IDENTITY_NOT_VERIFIED`), typed links (`TypedLink`, `LinkTargets`, `CatalogResolver`), `RunningNumbers`, and
   `DocumentTransitions` with its sealed `Result`; how an application handles each `FormsOutcome`; what the schema subset refuses and why; how to write a kind,
   a workflow and a template (a worked example from the test fixtures); the extension points: `IdentityVerifier`, `CatalogResolver`, the `IndexContributor` of the
   deadlines, the codec, and what is NOT one.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:java-core
   - Persona: documenter
2. `git-timestamp` (`git-timestamp/README.adoc`, `git-timestamp/doc/usage.adoc`, `git-timestamp/doc/extending.adoc`): what the RFC 3161 provider does and does not
   (the section `timestamp` of the shared configuration, `Rfc3161AnchorProvider.from`, the unconfigured `ServiceLoader` instance that never reaches the network,
   `timestamp.url`, `timestamp.trust`, `timestamp.credentials`), the trust model (PKIX to `timestamp.trust`, no revocation checking, the algorithms and the
   unsupported RSASSA-PSS), how an application passes the instance to `StoreProviders.select`, how a token is verified and what each failure means, and how to
   run against an authority (the in-process test authority). The extension guide says what a second `AnchorProvider` has to do and refers to `git-store` for the SPI.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:java-security
   - Persona: documenter
3. `git-directory` (`git-directory/README.adoc`, `git-directory/doc/usage.adoc`, `git-directory/doc/extending.adoc`): the catalogs and the person directory `git`
   (configuration keys `directory.repository`, `directory.persons.repository`, `directory.catalogs`, and `directory.confirmation-interval` once PLAN-16 has landed),
   `Catalogs` as `CatalogResolver`, `GitPersonDirectory` and how it attaches to a writer and its clone and refreshes after each delivered commit of `main`,
   the layout of `catalog/`, `persons/` and `erasures.yaml`, the subject hash and the pseudonym, the resolution of a reference and of a pseudonym
   including a former member, the lifecycle operations PLAN-16 added (first login, bind, prefilled entries, confirmation, erasure) and the server-side
   protection of `main` the module requires; the extension points (an application catalog and its schema, another `PersonDirectory` provider). A
   planned operation is not described in the present tense.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-dev-java:java-core
   - Persona: documenter
4. The examples are true: every code block of the three guides is either the verbatim body of a named test or is not code; the reference check of PLAN-30 covers
   the new documents (links, anchors, a `README.adoc` and a `doc/` directory in every module).
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core
   - Persona: module-tester

## Standing Constraints

- Conventions of `AGENTS.md`; no behaviour change: a defect found while writing is reported (the PR body and the inbox message), not fixed here.
- Every statement about an external product, standard or law cites the source it was checked against (RFC 3161 and the other citations `git-timestamp.adoc`
  carries keep theirs); a JGit behaviour is checked against JGit 7.8.1 and the version named (CLAUDE.md).
- Secrets (GDR-NFR-3): no example contains a token, password, key material, subject of a person, e-mail address or person name; the examples use the
  generators of `git-testing`.
- Documentation says what the code does: nothing planned is described in the present tense.
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION — the
  question tool names each finding key, the progress record records the selection as `operator-selected: {issue-key}: {reason}`, and the key is
  transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every remaining key
  operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head with the reference check green, and each of the three modules has `README.adoc`, `doc/usage.adoc` and `doc/extending.adoc`
  besides the specification PLAN-30 moved; every code example of the guides is traced to a test by name.
- The Sonar open-finding read at the head (open new-code issues plus security hotspots to review, and the rules left open) is `0` or every key is
  operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `git-forms`, `git-timestamp` and `git-directory` have no `README.adoc` and hold only `doc/LogMessages.adoc` (`ls <module>` at `a8a53a7`).
- OBSERVED: the `git` provider of `git-directory` and the `rfc3161` provider of `git-timestamp` are found through `ServiceLoader` as an UNCONFIGURED instance
  that cannot attach or reach the network; an application passes its own configured instance as a candidate to `StoreProviders.select`
  (`git-directory.adoc` 74-76 and `git-timestamp.adoc` 105-108, as the analysis re-read them) — a guide that says the provider is "found by configuration"
  alone is wrong.
- HYPOTHESIS: PLAN-27 and PLAN-16 have landed when this plan starts; their landing reports (`landings/PLAN-27.md`, `landings/PLAN-16.md`) are read at the outline
  and name what the guides may describe.

## Expected Surface

- HYPOTHESIS: `git-forms/` (README, `doc/usage.adoc`, `doc/extending.adoc`)
- HYPOTHESIS: `git-timestamp/` (README, `doc/`)
- HYPOTHESIS: `git-directory/` (README, `doc/`)
- OBSERVED: `AGENTS.md`
- OBSERVED: `README.adoc`
- HYPOTHESIS: `doc/README.adoc` (links to the module documentation)

## Dependencies and Sequencing

- Depends on: PLAN-30 (the layout and the reference check) — strictly sequential — and therefore on PLAN-27 and PLAN-16, whose behaviour the guides describe.
- Overlaps with: PLAN-31 and PLAN-33 only on `AGENTS.md`, `README.adoc` and `doc/README.adoc`; disjoint from them by module and directory.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-32-module-docs-forms-directory.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
