# Landing analysis: PLAN-29, personal data in schemas

- Pull request: #225, merged through the merge queue as `7169aa74` on 2026-12-24 16:27 UTC (head `c95bb876`, 47 files,
  +2696 / −271, one PR).
- Run: `/land-spec`, Opus 5.6. Landing message `rb-29-personal-data-in-schemas-001` (landing-check: complete except
  `total_tokens`; effort sent as `not-named`).
- Re-read after the merge: `merge_allowed: true`, 0 unresolved threads; `build (25)`, `build (27)`, `sonar-build`, `conclusion`
  and CodeRabbit pass. The gate counts 0 review-body findings against the run's 7 (known parser gap). Sonar's open count is
  **not re-verified**; the run reports 0. By the run's report CodeRabbit reviewed the final head.
- Plan profile: `consolidating`.

## Fidelity

`F/` = `git-forms/src/main/java/.../forms/`, `T/` its tests; lines at `7169aa74`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | Decision and requirements | yes | GDR-FORMS-21, ADR 0017, `data-protection.adoc`; all six owner decisions |
| 2 | Keyword `gdr-personal` | yes | `F/SchemaFields.java:100-618`, `F/SchemaChecks.java:140-176`; `T/PersonalDataTest.java` |
| 3 | Marked values shown nowhere | yes | `T/ListDocumentsTest.java:268`, `T/TransitionSecretsTest.java:190` |
| 4 | Search for them | yes | `DocumentQuery.withPersonalData`, `DocumentEntry.personalFields`; `T/DocumentSearchTest.java:559` |
| 5 | Documentation | yes, m2 | `extending.adoc` names every keyword and format |
| 6 | Four-eyes and the rules for every writer | yes, m1 | `FormsOutcome.NOTHING_RECORDED`; `T/FourEyesTest.java:180-270`, `T/StateRightOnDraftContentTest.java` |
| 7 | Old documents stay searchable | yes | `T/DocumentSearchTest.java:536` |

## Three-layer analysis

One read-only leaf (level 3; one landing, one leaf). By reading: no build, no test run. The orchestrator re-read m1 to m3 at their
lines; the rest is the leaf's reading. Layer 1 and 2: sound. Layer 3: no blocker, no major.

- **m1 minor, a listed transition can still go unrecorded:** `approve` names `x` in `distinct-from`, `x` is a self-loop on `save`,
  and its only edit lies outside the document's directory. The save writes a commit (`F/TransitionStep.java:415`), so it is not
  refused, but the rule reads the commits that changed the directory (`F/VersionHistory.java:79-83`) and finds nobody. It takes a
  caller that breaks the documented contract (`design.adoc:2916-2921`). PLAN-30 deliverable 1 refuses such an edit.
- **m2 minor, false document:** `git-forms/doc/design.adoc:253-254` quotes a detail the code does not have; the message is
  `gdr-personal: on a schema that marks no field` (as :3238 says).
- **m3 minor, `git-store`, older than this plan:** a failed write of the applied-draft reference lets the next save apply an old
  deletion again (`SaveAttempt.java:499`, `SaveTrees.java:92-97`). The run found it.
- Infos: a tag in a branch of `oneOf` or `if` that does not apply is found by a tag search (documented); the index holds what
  follows from marked fields (a condition, whether `met-by` is set), no value; no test combines `personalData` with a due
  criterion.

## Conformance

No broad catch or throw, reads through `RepositoryReader`, no dependency, no `.github` change, no test reads a document, legal
statements cite Regulation (EU) 2016/679.

## Run report leads

Confirmed: all seven deliverables, the residue; two defects beyond the spec fixed in the merge of a save, each with a test. The
run asks the owner to confirm two rules: a repeated call after a lost answer is refused as `NOTHING_RECORDED`, and a
`distinct-from` that names an `intermediate-save` transition is `MALFORMED` at load. Both follow from the decision of 2026-12-24
(nobody signs off unrecorded) and are documented; they stand unless the owner objects. Not checked: coverage, "seen failing
first".

## Routing (consolidating)

- PLAN-30: m1 (a test in deliverable 1), m2 (deliverable 4).
- PLAN-31 deliverable 4: m3.
- Stay here: the infos.
- Closed by this landing: PLAN-16 M1 to M5, PLAN-20 M2 and M3; contract D7.

## Metrics

Tokens unknown. 47 files, +2696 / −271.
