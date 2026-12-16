# PLAN-23: Allowed signers scoped by path (Audit Notary R6)

epic: libraries-iteration-2
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Audit Notary (epic `ui-extensibility`, finding `audit-notary-ui-extensibility-002`, requirement R6; staged by the
operator 2026-12-09) lets a configuration administrator push commits signed with their own key, and its configuration
shares a repository with documents. That key must count only under the configuration's path. Today (read at `d48de1c`)
an allowed-signers entry names a key, a validity period and a namespace and nothing about paths, so a key valid for the
repository is valid for every file in it. After this plan an entry may be restricted to one or more paths of the
repository, and a commit signed with such a key that changes a file outside those paths is treated like an unverifiable
commit. Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08, Q36).

## Deliverables

1. **Decision and requirement.** What the owner decides before code: (a) the form of the restriction in the
   allowed-signers file (proposed: one more option of the entry, a list of repository-relative paths, each a file or a
   directory with a trailing `/`); (b) which changed paths count for a commit (proposed: the paths that differ from the
   first parent, a rename counting both names; a merge commit counts what differs from its first parent; a root commit
   counts every file); (c) what the store does with an offending commit. Audit Notary expects, "for the library to
   confirm or counter", that the store stops reading the repository at the last commit before it and reports the
   offending commit, so that an administrator repairs it with a revert. The plan puts (a) to (c) to the owner through the
   question tool, one at a time, and records the answers in `doc/requirements/git-store.adoc` (the next free number) and
   `doc/concepts/identity-and-signing.adoc`. The answer to (c) is sent back to Audit Notary by the operator.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
2. **Path scope in the verification.** `AllowedSigners` reads the restriction (a malformed one makes the file
   unreadable, the detail naming the line and never the key or the path) and `SignatureVerification.verify` reports a
   commit whose key is restricted and which changes a file outside its paths as `UnverifiedCommit` with its own reason;
   `VerifySignatures` and the anchor verification (`anchor.signed.allowed-signers`) apply it unchanged. An entry without
   the restriction behaves as today. Nothing printed or logged names a key, a principal or a path (GDR-NFR-3).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
3. **The store's reaction (as decided in 1).** The reading side of `StoreIndex` and the fetch stop at the last good
   commit and report the offending one, or whatever the owner decided; an expected outcome is a result, never an
   exception.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Documentation.** `git-store` `design.adoc`, `usage.adoc` (the option in the allowed-signers file, a worked example
   from a test), `extending.adoc` where a provider is affected, the README, and the `AGENTS.md` paragraph.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Inbound from PLAN-03's landing (2026-12-13)

PLAN-03 changed `SignatureVerification`: a reference naming an annotated tag above 16 MiB is one `MALFORMED` finding,
and the oversized-tag test runs on an in-memory repository only (a lead: a file-backed reader was not shown to behave
the same). `Source-Commit` is now a reserved trailer key. Re-read `SignatureVerification`, `AllowedSigners` and
`IdentityTrailers` at `main`; it overlaps PLAN-06 on `PersonDirectory.java` and on `AGENTS.md`.

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine. Catch only specific
  expected exceptions, document what propagates, and state on every SPI what an implementation may throw.
- **Owner decisions are applied, not re-asked:** a question no spec settles goes to the owner through the question tool;
  deliverable 1 is such a question.
- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; use the
  names PLAN-22 introduced.
- **Conventions of `AGENTS.md`:** JPMS `module-info.java`, JSpecify `@NullMarked`, results instead of exceptions for
  expected outcomes, `CuiLogger` with a `LogRecord` holder and its holder test, JUnit 5, `cui-test-generator`, EasyMock,
  `DomainTermAbsenceTest`, Javadoc on every public type and method, license headers via `-Ppre-commit`.
  The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile
  stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and
  record the run.
- **Data protection (GDR-NFR-3):** personal data, a key's principal included, never appear in a commit message, trailer,
  log line or exception message.
- **Documentation:** requirement in `doc/requirements/`, design in `<module>/doc/design.adoc`; written to the rules of
  PLAN-01 (`doc/README.adoc` style section). No test verifies a document (owner, 2026-12-04).
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands
  in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- A test shows a commit signed with a path-restricted key that changes only files under its paths as verified, and one
  that also changes a file outside them as unverified with the reason of deliverable 2; a key without the restriction
  verifies both.
- A test shows a malformed restriction making the file unreadable with a detail that names the line and no key, principal
  or path.
- A test shows the store's reaction decided in deliverable 1 on a history whose third commit is offending.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `AllowedSigners` reads an allowed-signers file with validity periods and a namespace and has no path option (`AllowedSigners.java` 159, 283 and the `Options` class at 400 at `d48de1c`).
  - verdict: corroborated | checked_at: 1518243b | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: AllowedSigners.java unchanged since d48de1c: read 163 and 199, check 268; no path option in the parsed entry
- OBSERVED: `SignatureVerification.verify` returns the commits it cannot verify as `UnverifiedCommit(commitId, reason)` (`SignatureVerification.java` 147, 186 at `d48de1c`).
  - verdict: corroborated | checked_at: 1518243b | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: SignatureVerification.java changed by PLAN-03 only (20 lines): UnverifiedCommit record now 149, verify 188
- HYPOTHESIS: an option the parser does not know makes the entry malformed — confirm or refute at `AllowedSigners.Options` (verify-at-outline).
  - verdict: corroborated | checked_at: c4fcfe23 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: AllowedSigners option parser refuses an option it does not know; the new paths option was added to it (three-layer read, AllowedSigners.java:437-528)
- HYPOTHESIS: no reading path of the store stops at a commit today — confirm or refute at `StoreIndex` and `StoreWriter` fetch (verify-at-outline).
  - verdict: corroborated | checked_at: c4fcfe23 | by: libraries-iteration-2/analyze | rescoped: n/a | evidence: no reading path of the store stopped at a commit before c4fcfe23; BranchHold is new (three-layer read)
- Verify-first clause: Audit Notary's statements about its own repository (its ADR-0006 amendment and AUN-CONF-4) are not checkable here and are leads, not facts.

## Expected Surface

- OBSERVED: `git-store/src/main/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/src/test/java/de/cuioss/git/document/store/`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-store/README.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/concepts/identity-and-signing.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-03, PLAN-22
- Overlaps with: PLAN-03 (same `git-store` sources; it lands first).
- Adjacent to: PLAN-24 (aliases and links); it follows this plan, which changes the store's reading side first.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-23-signers-scoped-by-path.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
