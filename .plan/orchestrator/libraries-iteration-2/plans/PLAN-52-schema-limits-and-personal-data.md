# PLAN-52: A schema check is bounded, and the search for personal data misses no key

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The medium findings of the quality report on the schema side of `git-forms`: FORMS-B-3, FORMS-B-4, FORMS-B-6 and FORMS-B-18
(`doc/quality-report/git-forms-schema.adoc`), SEC-D-3 (`security-input.adoc`) and SEC-C-3 (`security-identity.adoc`), with the low finding
FORMS-B-5, which lies in the same calls as SEC-D-3. Each finding holds its evidence and its recommendation; read it there first. After this
plan a small document cannot exhaust the memory or hold a repository for seconds, a check a schema declares is made or the schema is refused,
and an operator who follows the guide on erasure is not told that a name is gone while it still stands in the file.

## Deliverables

1. **The work of one check is bounded for a recursive schema** (FORMS-B-3). Two branches that describe the same children double the
   evaluations per level of the data; 400 characters of flow YAML ended the test process with an `OutOfMemoryError`.
   - `MandatoryFields` shares the set of entered schemas per value across every schema applied to its parent, as `SchemaFields` does, so a
     schema is walked once per value. The missing fields it reports, and their order, stay the same.
   - The validator evaluates every branch and remembers nothing.
     **Question to the owner, before the code:** the evaluations of one check share a budget, beside that of the matches
     (`MatchBudget`), and a document beyond it is `INVALID` with a finding that names the limit (recommended: the usual tree of conditions
     stays possible, and only a document nested deep in it is refused), or a schema that reaches one child through two branches is refused on
     loading. The budget also covers the evaluations of `EvaluatedLocations`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **`uniqueItems` costs one look per item** (FORMS-B-18). An evaluator of its own, put into the validator beside those of `BoundedPatterns`,
   compares through a hash set. It answers what the evaluator of the library answers, for numbers of another written form and for nested
   objects too, and is made only where the dialect makes one.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **A nested schema of another dialect is refused** (FORMS-B-4). `$schema` is checked at every schema object of the file by the rule of the
   root, `MALFORMED` with a reason that quotes nothing of the schema. A property named `$schema` below `properties`, and a literal value,
   are no such keyword.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
4. **A value whose YAML would be too long is refused while it is written, as a result** (SEC-D-3, FORMS-B-5). `YamlWriter` counts while it
   writes and stops at the limit of the reader, with its nested blocks written into the one buffer. The five callers in the package that
   write a document or a part take a result, so `perform`, `complete`, `reopen`, `attach` and `detach` end as the passed-on `MALFORMED`
   naming the file, never with an `IllegalArgumentException`. The public `encode` keeps its exception. The bytes of every accepted value stay
   the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
5. **A key below a mark counts as a value** (SEC-C-3).
   **Question to the owner, before the code:** a key the schema does not declare counts as held personal data when it lies below a mark, also
   with an empty value and with the mark on `additionalProperties` or `patternProperties` (recommended: the search then answers the document
   until the key is removed), or the behaviour stays and the guide says that such a key is removed and not emptied. The finding names the
   object that holds the key and never the key. The case "fields without a value" of `PersonalDataTest` follows the answer.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
6. **Documents.** The requirements and the design of the changed rules; the usage guide of `git-forms`: the limits in _Write a schema_ and
   _Limits_, a removed instead of an emptied key, and in the list _What to know before relying on it_ and the consequences of ADR 0017 that a
   renamed or removed property that was marked hides its stored values (FORMS-B-6: such a property stays in the schema, marked and optional,
   until no document holds it). Javadoc, `AGENTS.md`, a `*Fixed:*` line for each of the seven findings.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- Every check stays as strict as it is: a bound refuses a document or a schema, it never lets one pass unchecked.
- A bound does not depend on time: the same document and schema give the same answer on every machine. Tests of the cost count work and
  measure no time.
- An `OutOfMemoryError` or a `StackOverflowError` is not caught.
- Left out on purpose, no work here: SEC-B-4 and SEC-B-8 (`VerifyFourEyes`), and the other low findings of the report.
- Each behaviour starts with a test that asserts the right behaviour and fails before the fix.
- Outside `git-forms/` no production file is changed. PLAN-48 and PLAN-51 work in `git-store`; a need for a change there is a question to the
  owner. `git-directory` and `git-messaging-inbox` use the schema and the codec: their tests stay green unchanged.
- Verify a claim about `dev.harrel:json-schema` against its source and name the version checked (1.9.1).
- **GDR-NFR-3 is the measure:** a detail names a position, a key of the schema or a rule, never a value.
- A question this spec does not settle goes to the owner through the question tool.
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
- Tests check data nested 20 levels and more against the recursive schemas of FORMS-B-3 (`oneOf` and `allOf` of two branches): each ends in a
  result by the owner's answer, and a tree of conditions of ordinary depth stays valid. A test shows that `MandatoryFields` walks each schema
  once per value and reports the same missing fields.
- A test checks a list of distinct texts under `uniqueItems` by counted comparisons, and duplicates of each kind (`1` and `1.0`, nested
  objects with another key order) are still found.
- A test loads a file whose nested schema names Draft 7, with and without an `$id`: `MALFORMED`; a property named `$schema` loads.
- A test submits a small document whose YAML would exceed the limit: a result, nothing written, and the writer stopped at the limit. The same
  for a part, for a stage operation and for an attached file.
- A test empties the value of an undeclared key below a mark: the search answers by the owner's answer; it never names the key.
- Each of these tests of a behaviour fails at `e2351dfe`.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `MandatoryFields.collectProperties` starts a new map of entered schemas per calling schema (`MandatoryFields.java:131-161`), at `e2351dfe`.
  - verdict: corroborated | checked_at: e2351dfe | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: MandatoryFields.java:131-161
- OBSERVED: the only check of `$schema` looks at the root of the file (`FormSchema.java:226-229`), at `e2351dfe`.
  - verdict: corroborated | checked_at: e2351dfe | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: FormSchema.java:226-229
- OBSERVED: `YamlDocumentCodec.encode` measures the text after `YamlWriter` has written it whole and throws `IllegalArgumentException` (`YamlDocumentCodec.java:118-122`), at `e2351dfe`.
  - verdict: corroborated | checked_at: e2351dfe | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: YamlDocumentCodec.java:118-122
- OBSERVED: `SchemaFields.holdsValue` looks at the values of an object and never at its keys (`SchemaFields.java:168-176`), at `e2351dfe`.
  - verdict: corroborated | checked_at: e2351dfe | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: SchemaFields.java:168-176
- OBSERVED: `UniqueItemsEvaluator` of `dev.harrel:json-schema` 1.9.1 compares each item with every earlier one unless `canUseNativeEquals` holds for the node, at `e2351dfe`.
  - verdict: corroborated | checked_at: e2351dfe | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: json-schema-1.9.1-sources.jar UniqueItemsEvaluator
- HYPOTHESIS: an `EvaluatorFactory` of the module can count every evaluation of the validator and end a check early without changing its other answers (order of the evaluators, annotations); confirm in the source of 1.9.1 before deliverable 1 is built on it.
  - verdict: unverifiable | checked_at: e2351dfe | by: libraries-iteration-2/next | rescoped: n/a | evidence: the run confirms it before the deliverable
- HYPOTHESIS: `DataNode.equals` and `hashCode` agree with the comparison the library makes for `uniqueItems`; confirm before deliverable 2 relies on it.
  - verdict: unverifiable | checked_at: e2351dfe | by: libraries-iteration-2/next | rescoped: n/a | evidence: the run confirms it before the deliverable

## Expected Surface

- OBSERVED: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/adr/0017-A_schema_marks_personal_data_and_the_library_finds_the_marked_fields_and_clears_none.adoc`
- OBSERVED: `doc/quality-report/git-forms-schema.adoc`
- OBSERVED: `doc/quality-report/security-input.adoc`
- OBSERVED: `doc/quality-report/security-identity.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-49
- After PLAN-49 (the same package of `git-forms`), which landed with #280 `e2351dfe`. Beside PLAN-48 and PLAN-51 it shares `AGENTS.md` alone:
  whoever lands second takes `main` in.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-52-schema-limits-and-personal-data.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
