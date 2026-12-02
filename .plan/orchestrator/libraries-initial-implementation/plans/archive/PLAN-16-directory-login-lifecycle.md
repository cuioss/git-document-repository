# PLAN-16: git-directory — first login, periodic confirmation, erasure, prefilled entries

epic: libraries-initial-implementation
workstream: WS-04

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Complete `git-directory` with the person life cycle: first login with a memory-only pseudonym, prefill and the
create-or-bind choice checked atomically on every save attempt (GDR-DIR-3), periodic confirmation (GDR-DIR-5), erasure
as one commit on `main` that deletes the entry and appends to `erasures.yaml` without rewriting history (GDR-DIR-6),
and prefilled unbound entries saved by an administrator and bound only by a first login (GDR-DIR-7).

## Deliverables

1. First login (GDR-DIR-3): entry required with prefill; binding candidates for entered memberships; create vs bind;
   save on `main` without review or release, effective immediately; author and `Actor` = the held or the bound
   pseudonym; per-attempt checks (subject hash unbound, chosen entry still unbound and matching) made atomic by the
   push with lease; not bindable.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security
   - Persona: implementer
2. Prefilled entries (GDR-DIR-7): unbound entry (no subject hash, no `confirmed`, ≥ 1 membership) under a new
   pseudonym by an administrator, editable until bound, resolving like a bound entry, authoring no save before its
   binding commit.
   - Skills: pm-dev-java:java-core
   - Persona: implementer
3. Confirmation and erasure (GDR-DIR-5/6): `directory.confirmation-interval` listing and confirming; erasure commit
   with the erasure item (`pseudonym`, `date`, `memberships`), administrator's trailers, former-member resolution
   afterwards, a later login of the same `authority` + `subject` getting a new unlinked pseudonym.
   - Skills: pm-dev-java:java-core
   - Persona: implementer
   - Folded from the landing of PLAN-15 (`landings/PLAN-15.md` L1-1): `DirectoryConfiguration` of PLAN-15 reads only `directory.repository`,
     `directory.persons.repository` and `directory.catalogs`; this deliverable adds the key `directory.confirmation-interval` (an ISO 8601
     period, absent disables it, a malformed value `MALFORMED` naming the key path and never the value) to the configuration reader AND to the
     Configuration table of `git-directory.adoc` (24-42, where the key is absent today).
4. Tests: concurrent first logins of one identity, concurrent binds of one entry, interrupted first login leaving
   nothing in Git, erasure then re-login, GDR-NFR-3 log capture; specification state updated ("git-directory
   implemented").
   - Folded from the landing of PLAN-15 (`landings/PLAN-15.md` L1-4, L2-3, L2-4), the test gaps of the shipped read side, in the same module:
     a test that fails when the pseudonym stops using `SecureRandom` (a fixed-seed `java.util.Random` must fail it) and a fixed known-answer
     vector for the subject hash in place of `SubjectHashTest.expected()`, which recomputes the code's own formula; the refresh failure keeps
     the previous index and logs `GIT_DIRECTORY-102` (`GitPersonDirectory` and `Catalogs`), the `RuntimeException` catch of
     `CatalogSnapshot.validate`, a rewind or deletion of `main` delivering no refresh, and the order of two refreshes; and a `ServiceLoader` test
     that performs a lookup (the present one reads `module-info.class`; no `META-INF/services` file exists, so the "default provider" is
     reached on the class path only through a candidate passed to `StoreProviders.select`: record the decision, a services file or the
     module path lookup, and the specification wording that follows). Two small documentation corrections of the same landing: the
     log catalogue overview of `git-directory/doc/LogMessages.adoc` says "the one residue" although configured paths are logged too, and the
     requirement that the Git server refuse deleting `main` and the id rule of GDR-DIR-1 (no name or e-mail address as an id) each get a
     numbered statement or a pointer from GDR-NFR-3 (L1-2).
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
5. Hardening of the read side delivered by PLAN-15, the layer-3 minors of its landing (`landings/PLAN-15.md` L3-1 to L3-5 and L2-2), folded on
   the operator's word of 2026-12-01; each with a failing-first test, and each a result or a documented decision, never an exception:
   (a) a parent cycle of two or more teams is refused like the self-parent (`CatalogSnapshot.checkParents`, 337-351: today only the self-parent and a
   missing parent are refused, so `a` parent `team:b` and `b` parent `team:a` pass and a consumer that walks `CatalogEntry.parent()` loops for
   ever); (b) `erasures.yaml` (`PersonIndex.erasures`, 176-210) stops being all-or-nothing, or the all-or-nothing rule is kept and the specification
   states why: one malformed item or one duplicate pseudonym must not turn every erased pseudonym into `NOT_FOUND`; the specification also states
   which of two sources wins for a pseudonym that has both a `persons/` file and an erasure item (the code lets the member win); (c) a failed
   refresh (`GitPersonDirectory.refresh` 261, `Catalogs.refresh`) is retried or marked stale for the callers, so that an erased person's entry is not
   served from memory with no signal; (d) an unquoted YAML scalar that resolves to a number, boolean or null as `id` or `name` (`CatalogSnapshot`
   407; the person entry's `name`) no longer blanks the whole catalog silently: refuse the one entry or state the quoting rule in the
   specification and in the detail; (e) `GitPersonDirectory.heldInMemory` (345-360) is bounded (an eviction or a ceiling that ends as a result), `attach()`
   checks that the clone is the writer's, and a closed subscription allows a new attach or the instance says it is closed; (f) the number of
   files read per tree is bounded (`PersonIndex` 119: every new commit of `main` re-reads and re-parses every `persons/*.yaml` and every catalog entry
   file) and a commit that touches none of those paths does not re-read them.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer

## Standing Constraints

- Conventions of `AGENTS.md`: JPMS (`module-info.java`, module name `de.cuioss.git.document.<suffix>` repeated as the
  automatic module name, `exports` added with the first public class of a package), `@NullMarked` packages with
  `@Nullable` where needed, results instead of exceptions for expected outcomes (GDR-GEN-3), `CuiLogger` with a
  `LogRecord` holder per module and a documented log-message catalogue for every INFO/WARN/ERROR identifier
  (GDR-GEN-4), Javadoc on every public type and method, license header via `-Ppre-commit`, tests with JUnit 5 /
  `cui-test-generator` / EasyMock against the `git-testing` fixtures and without network access.
- Secrets (GDR-NFR-3): no token, password, key material, subject of a person, e-mail address or person name in a result
  detail, exception message, log message or commit metadata; tests assert it with a JUL log capture
  (`cui-test-juli-logger`) and with checks of result details.
- Verify every claim about a JGit API against JGit 7.8.0 source or documentation and name the version (CLAUDE.md).
- Build only through the canonical commands in `CLAUDE.md` (compile, `verify -Ppre-commit`, `verify`); never call
  `javac` or `mvn` ad hoc.
- No dependency without the owner's approval (AGENTS.md). Approved on 2026-11-17: JGit 7.8.0, `cui-test-generator`,
  JUnit 5, EasyMock, `cui-test-juli-logger`, Lombok, `cui-java-tools`. Any other library is put to the owner through
  the question tool BEFORE it is added, with the alternatives considered, and the spec document's "open" statement
  is replaced by the decision.
- Do not touch `.github/project.yml` (every PR that does starts the release workflow; AGENTS.md § Releases).
- When a module gains code, update its state in `doc/concepts/module-structure.adoc` (State column), the
  "Current state" paragraph of `AGENTS.md`, and the "planned / not yet implemented" wording of its specification
  document. When a module is created, add it to the root `pom.xml` `<modules>`, to the module table of `AGENTS.md`,
  and to the layering guard of PLAN-06 (GDR-GEN-1).
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition
  {falsepositive|wontfix}`. The lane never records a dismissal of its own; a dismissal the run cannot transmit is a
  blocker. The merge gate reads the open-finding count at the head — `0`, or every remaining key operator-selected;
  an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head with GDR-DIR-3/5/6/7 each covered by a test naming the requirement id; every
  GDR-DIR requirement is then covered.
- The Sonar open-finding read at the head (open new-code issues plus security hotspots to review, and the rules left
  open) is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the first-login atomicity rule ("every attempt of the save, the re-applications of GDR-STORE-3 included,
  must check against the tip") is specified in `doc/specification/git-directory.adoc` § GDR-DIR-3.
  - verdict: corroborated | checked_at: 2036ac3d3e19c24d9715dc2e629e1e81aa0bb081 | by: libraries-initial-implementation/analyze | rescoped: n/a | evidence: re-read at 2036ac3 by the leaf: git-directory.adoc 251 still states that every attempt of the save, re-applications of GDR-STORE-3 included, checks against the tip and that the push with lease makes the check atomic
- HYPOTHESIS: `git-store`'s save lets the caller run a check against the tip on every re-application attempt —
  confirm/refute at the save implementation PLAN-08 lands in `git-store/` (its save operation / edit callback type)
  (verify-at-outline); refuted → report the gap via the inbox rather than editing `git-store`.
  - verdict: corroborated | checked_at: 2036ac3d3e19c24d9715dc2e629e1e81aa0bb081 | by: libraries-initial-implementation/analyze | rescoped: n/a | evidence: re-read at 2036ac3: StoreWriter.save(Author, Attestation, DocumentKey, Map, String, SaveStep) at StoreWriter.java 328 and SaveStep.Attempt tip() 78, tipContent(path) 87, paths(directory) 119; the step runs on every attempt after the conflict check; the landing changed nothing in git-store

## Expected Surface

- HYPOTHESIS: `git-directory/` (new module — not a top-level entry at HEAD, so the surface reader reports it
  unresolved; the overlap with the other WS-04 plans is enforced by queue order, not by the gate)
- OBSERVED: `doc/specification/git-directory.adoc`
- OBSERVED: `doc/concepts/module-structure.adoc`
- OBSERVED: `AGENTS.md`
- HYPOTHESIS: `doc/README.adoc` (Specification section: which requirements are implemented)

## Dependencies and Sequencing

- Depends on: PLAN-28 (**shipped 2026-11-30, PR #86 `0681d36`**: the person key and the login lifecycle are `authority` and `subject` and application callbacks, no token, `iss`, `sub` or `sid`; this spec's
  vocabulary was re-scoped by the `cleanup` of 2026-11-30), PLAN-15 (**shipped 2026-12-01, PR #95 `3c953fb`**: the module `git-directory` with the catalogs, the read side of the person directory `git` and the resolution; the five write operations of `GitPersonDirectory` answer `REFUSED` naming this plan; `GitPersonDirectory.heldInMemory` holds the memory-only pseudonyms, `PersonIndex` the read side, `SubjectHash` and `Pseudonyms` the formats; the lines cited from it are re-read at the outline), and through PLAN-14 and PLAN-13 on PLAN-09 deliverable 5 (the per-attempt save step: the hypothesis
  of the Claim Labels was contradicted at `c1e02fc` — PLAN-08's `StoreWriter.save` had no such step — and the gap was folded
  into PLAN-09 on 2026-11-21; **it holds at `1c4d3e7`**: `StoreWriter.save(Author, Attestation, DocumentKey, Map, String, SaveStep)` at `StoreWriter.java` 294-295 and `SaveStep.Attempt.tip()` and
  `tipContent(path)` at `SaveStep.java` 78 and 87). The check against the tip of GDR-DIR-3 is that step. The lifecycle signatures are already declared by `PersonDirectory` (`bind(pseudonym, authority, subject)`,
  `saveUnbound`, `unbound(Set<Membership>)`, `erase`: `PersonDirectory.java` 87-123).
- Overlaps with: PLAN-15 — strictly sequential.
- Adjacent to: application-side authentication — the application supplies the `Attestation` (ordered `Trailer` pairs) and, where it requires one, an `IdentityVerifier`; the module never sees a token.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-16-directory-login-lifecycle.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
