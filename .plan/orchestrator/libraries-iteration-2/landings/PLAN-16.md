# Landing analysis: PLAN-16, workflow integrity

- Pull request: #220, merged through the merge queue as `9a7e031a` on 2026-12-23 18:44 UTC (head `97c05961`, 50 files,
  +6766 / −393, one PR).
- Run: `/land-spec`, Fable 5.2. Landing message `rb-16-workflow-integrity-001` (landing-check: complete except
  `total_tokens`).
- Re-read after the merge: `merge_allowed: true`, 0 unresolved threads; `build (25)`, `build (27)`, `sonar-build` and
  `conclusion` pass. The gate counts 0 review-body findings against the run's 9 (known parser gap). Sonar's open count is
  **not re-verified**; the run reports 0.
- By the run's report CodeRabbit last reviewed `9f6c28a8`; of `2174339d` it checked one fix, `97c05961` (one test
  assertion) nobody reviewed. Sourcery refused the pull request by size.
- Plan profile: `consolidating`.

## Fidelity

`F/` = `git-forms/src/main/java/.../forms/`, `T/` its tests; lines at `9a7e031a`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | Frozen final state | yes | `F/TransitionGuards.java:172`, `F/TransitionStep.java:213`; `T/FrozenStateTest.java:278` |
| 2 | Reopen on save | yes | `F/Workflow.java:124`; `T/ReopenOnSaveTest.java:82` |
| 3 | Reviewed revision | yes | `F/TransitionGuards.java:230-310`; `T/ReviewedRevisionTest.java:141,279` |
| 4 | Four-eyes and `VerifyFourEyes` | partly | M1: a listed transition that writes no commit names nobody |
| 5 | Deadline rules | yes | `F/Deadlines.java`, `F/Deadline.java`; `T/DeadlineRulesTest.java:197` |
| 6 | Documentation | partly | M2 to M4: false statements |
| 7 | Names of a configuration | yes | `F/SchemaChecks.java:320-325`, `F/KindConfiguration.java`; `T/ConfigurationNamesTest.java` |
| 8 | State right for draft content; resume by its own transition | yes | `F/TransitionContext.java:119-139`; narrow gap M5 |

## Three-layer analysis

One read-only leaf (level 3; one landing, one leaf). By reading: no build, no test run. The orchestrator re-read M1 to
M5 to the end of their call chains, I1 and I3; I2, I4 and the "no defect" answers are the leaf's reading. Verdict: layer 1
two premises false; layer 2 deliverables 4 and 6 partly met; layer 3 one major, no blocker.

- **M1 major, four-eyes bypassed by a transition that writes no commit.** Workflow with `check` (`review` to `review`,
  mechanism `save`) and `approve` with `distinct-from: [check]`. A person performs `check` without edits: the draft changes
  nothing, the store calls no step and writes no commit (`git-store/.../SaveAttempt.java:163-165`), `F/UnchangedSave.java`
  verifies the tip and answers `Performed`. No commit carries `Transition: check` and the `Actor`, so
  `F/TransitionGuards.java:372` finds nobody, the same person performs `approve`, and `VerifyFourEyes` reports nothing.
  `Workflow.parse` accepts such a list; the self-loop `note` of the tests always carries edits. The spec's premise that every
  performed transition leaves its trailer is false (layer 1).
- **M2 minor, false documents:** the reviewed commit is no key of the workflow file, it is `Change.reviewed` per call.
  `usage.adoc:370`, `extending.adoc:315`, ADR 0016 (:9, :188), `git-forms/README.adoc:30`. ADR 0016:189 says `Attachments`
  checks each rule on every attempt of a save; it saves nothing and checks the frozen state and the right of the state once.
- **M3 minor, false document:** `usage.adoc:928` tells the caller of `CHANGED_SINCE_REVIEW` to perform again with the current
  commit. After a finalize that failed after its save the tip is that save's own commit, which
  `F/TransitionGuards.java:304` refuses; only the commit first reviewed, or none, resumes it (`usage.adoc:425` is right).
- **M4 minor, false document:** "only the library writes `Transition: gdr-reopen`" (`design.adoc:2697`, `F/Workflow.java:121`,
  ADR 0016:210, GDR-FORMS-18 at `git-forms.adoc:355`): `Attestation.operation` of `git-store` is public, so a caller of
  `StoreWriter.save` can write it.
- **M5 minor, code and document, fails closed:** `F/TransitionContext.java:132` compares the draft with its merge base, the
  save takes the changes since the applied draft (`git-store/.../SaveTrees.java:95`). After a save that kept a newer draft,
  a call that saves no changed content is asked for the right of the state; and when the newer draft takes the saved content
  back, every call without edits ends as `CONFLICT` (`draft: content written during the call`). `design.adoc:1457`, "the
  next call finds the content and asks", is false there.
- I1 info: `possible` answers `samePerson` `false` for `editors` when the caller's draft holds content; the call is then
  `SAME_PERSON` (`F/TransitionRunner.java:295`). `design.adoc:1487` "whatever its right": a denied right answers first.
- I2 info: a finalize into a frozen state that ended without its version is retried through the checks against current
  catalogs (`F/TransitionStep.java:283`); if a link target has gone, the document gets no version and cannot be changed.
- I3 info: `git-forms/README.adoc:105` names the requirements up to GDR-FORMS-16; there are 20.
- I4 info: `VerifyFourEyes` checks versions only, so a rule on a `save` transition has no check in CI.

## Conformance

No broad catch or throw, no new conversion of JGit exceptions, no historical wording, no test reads a document, no
dependency, no `.github` change, no person or value in a detail.

## Run report leads

Confirmed: F-1, F-3, F-5, F-6, F-8, the surface delta. Overstated: "4 yes", "6 yes". Not checked: fail-first counts, test
count, coverage, F-7.

## Routing (consolidating)

- PLAN-29 deliverable 6: M1, M2, M3, M4 (documents), M5. PLAN-20 has six deliverables, PLAN-24 seven; PLAN-29 is the one
  open plan with room that claims these files.
- PLAN-20, re-grounding: F-3 of the run (`gdr-tag` joins `LinkFields.FORMATS`), I3, the new shape of `Deadlines.Entry`.
- Owner questions, Open Defects: what a listed transition without changes does (M1); F-1 of the run, files outside the
  directory of a call; F-4, a deadline field inside a part.
- Stay here: I1, I2, I4, F-2 (a draft written while a finalize into a frozen state runs), F-5, the inbound D8.
- Closed by this landing: PLAN-15 L3-1 and L3-2; the owner questions (1) and (2) of PLAN-14.
- Run residue for `/land-spec`: the gate reached its learned timeout once and needed `--timeout 1800`.

## Metrics

Tokens unknown. 50 files, +6766 / −393.
