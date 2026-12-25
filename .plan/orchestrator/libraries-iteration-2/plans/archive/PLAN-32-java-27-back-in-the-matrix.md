# PLAN-32: Java 27 back in the CI matrix

epic: libraries-iteration-2
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Java 27 was taken out of the CI matrix on 2026-12-24 (operator; pull request #228, `chore/ci-java-27-pause`): CI installs JDK 27
through `api.adoptium.net`, which Eclipse Adoptium took offline during a security incident, so `build (27)` failed in the step "Set
up JDK 27". GDR-GEN-2 asks for tests on Java 25 and 27, so this is a pause.

**Not before Saturday, 2026-12-26 (operator).** Test then. If the API still answers with an error, change nothing, report it and test
again later.

## Deliverables

1. **Test and restore.** Read `https://api.adoptium.net/v3/info/available_releases` once, without retries: Adoptium asks automation
   to pause them. When it answers and the statement on the incident gives no reason against its downloads, set `java-versions` in
   `.github/project.yml` back to `'["25","27"]'` and remove the comment above it.
   - Skills: pm-documents:ref-documentation
   - Persona: implementer
2. **Catch up on Java 27.** Name every change merged to `main` while the matrix ran on Java 25 only. The first run with
   `build (27)` covers them together; fix what fails there.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

## Standing Constraints

- **Approved by the operator (2026-12-24):** this one change of `.github/project.yml`. `release.current-version` and
  `release.next-version` stay as they are. The merge starts the Release workflow: check afterwards that its guard skipped it.
- No other source of JDK 27 (another distribution, a mirror) without the owner's word.
- No dependency change. No test verifies a document (owner, 2026-12-04).

## Done when

- `.github/project.yml` on `main` names Java 25 and 27, without the comment.
- A CI run at or after that merge shows the job `build (27)` green. A pull request that changes `project.yml` only skips the builds, so
  read the job in the run of the merge queue or of `main`, or in the next pull request that changes code.
- The Release run of the merge published nothing.

## Claim Labels

- OBSERVED: `build (27)` of pull request #227 failed in "Set up JDK 27" on 2026-12-24 20:16 UTC, and the Adoptium API answered with a
  notice that it is offline because of a security incident.
- HYPOTHESIS: the API is back on 2026-12-26; confirm before any change.

## Expected Surface

- OBSERVED: `.github/project.yml`

## Dependencies and Sequencing

- Depends on: none
- May run beside every other plan.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-32-java-27-back-in-the-matrix.md effort=high
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
