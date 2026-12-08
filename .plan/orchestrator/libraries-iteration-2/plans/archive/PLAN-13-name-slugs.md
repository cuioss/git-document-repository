# PLAN-13: Name-based document paths — implementation

epic: libraries-iteration-2
workstream: WS-05

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Implement the name-based directory of a document as decided by the ADR of PLAN-12 (read it first: it holds the owner's
answers to the adversarial review in `.plan/orchestrator/libraries-iteration-2/plans/PLAN-12-name-slugs-concept.md`).
The ULID stays the identity in every reference, link, tag and commit message; only the directory follows the name.
Where the ADR decided otherwise than the deliverables below assume, the ADR wins and the plan reports the difference.

## Deliverables

1. **Slug rule.** A pure function from a document name to a slug, to the pattern of the ADR (character set,
   transliteration, length, device names, the empty fallback). Property-based tests over generated names
   (`cui-test-generator`): the output always matches the pattern, is idempotent, and never empty.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **Name reservation in `git-store`.** The per-collection reservation on one shared reference, taken and released by
   compare-and-swap; the suffixes (creation date of the ULID in UTC, then a number; type numbering without a name);
   idempotent for the same ULID; released or expired after a failed save; retired slugs as the ADR decided.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **Path mapping.** `DocumentPaths`, the index, release and change detection find a document's directory through its
   ULID instead of deriving it; path history and diffs go by ULID across renames.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **Rename on name change.** On the events the ADR names (`save` and `release`, or release only), the step moves the
   directory to the new slug in the same commit; drafts and `StateMerge`/`DraftStaging` work relative to the document
   root and are mapped onto the tip's directory on every attempt.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
5. **Conflict tests.** One test per finding of PLAN-12: two users create the same name on two branches; a draft
   against a concurrent rename; two concurrent renames; a rename to a name another document holds; a retry across
   midnight gives the same slug; a name equal to a suffixed slug; the create result naming the holder of the bare
   name.
   - Skills: pm-dev-java:junit-core
   - Persona: module-tester
6. **Documentation.** Design sections in `git-store` and `git-forms`, usage and extending guides, the `git-forms`
   README diagram with the slug directory; `AGENTS.md` "Current state" of both modules.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter

## Standing Constraints

- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine.
- **Data protection (GDR-NFR-3):** a name or slug never appears in a commit message, trailer, log line or exception
  message; commit messages keep the ULID (`Release <collection>/<ulid> v<n>`).
- **Conventions of `AGENTS.md`:** results instead of exceptions for expected outcomes, `CuiLogger` with the module's
  `LogRecord` holder, JUnit 5, `cui-test-generator`, EasyMock (HO-12), Javadoc on every public type and method.
- **No test verifies a document** (owner, 2026-12-04). Design and guides written to the rules of PLAN-01.
- A finding that needs a decision the ADR does not hold is put to the owner through the question tool.
- No dependency without the owner's approval (a transliteration library included: use `java.text.Normalizer`); do not
  touch `.github/project.yml`. Build through the canonical commands in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 21, 25, 27).
- Every conflict case of deliverable 5 has a test that fails without the reservation or the relative draft mapping.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19).
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the ULID-keyed references and `DocumentPaths` in `git-store/doc/design.adoc` at `e7dfc32`.
- HYPOTHESIS: the reservation reuses `ReferenceUpdater`'s compare-and-swap; the ADR of PLAN-12 confirms or replaces it.

## Expected Surface

- HYPOTHESIS: `git-store/src/main/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-store/src/test/java/de/cuioss/git/document/store/`
- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-store/doc/`
- HYPOTHESIS: `git-forms/doc/`
- HYPOTHESIS: `git-forms/README.adoc`
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-11, PLAN-12
- Before PLAN-09 and PLAN-10 if possible: the messaging link names the ULID, not the path.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-13-name-slugs.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
