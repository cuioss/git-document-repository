# Landing analysis: PLAN-15, workflow format and rights

- Pull request: #212, merged through the merge queue as `b78ba393` on 2026-12-23 12:27 UTC (head `6d12648d`, 67 files,
  +4536 / −579, one PR).
- Run: `/land-spec`, Fable 5.2, `effort=high`. Landing message `rb-15-workflow-format-and-rights-001` (landing-check:
  complete except `total_tokens`).
- Re-read at 12:58 UTC: `merge_allowed: true`, 0 unresolved threads; CI `verify` on Java 25 and 27 and `sonar-build` pass.
  The gate counts 0 review-body findings against the run's 3 (known parser gap). Sonar's open count is **not
  re-verified**: `read_open_issues` answers `undecidable` (`head_revision_unavailable`), the run reports 0.
- CodeRabbit reviewed up to the final head. Three owner questions asked by the run, each answered as recommended.
- Plan profile: `consolidating`.

## Fidelity

`F/` = `git-forms/src/main/java/.../forms/`, `FT/` its tests, `S/` and `ST/` the same of `git-store`; lines at `b78ba393`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | One workflow format | yes | `F/Workflow.java:217-237,506-568,638-654`; `FT/WorkflowFormatTest.java:68,81`, `FT/WorkflowApplicationFileTest.java:54,62` |
| 2 | Rights, decided by the application | yes, with L3-1, L2-1 | `F/AccessGate.java:73-119`, `F/TransitionRunner.java:205,291,305,383`, `F/Attachments.java:275-293`; `FT/AccessCheckTest.java`, `FT/AttachmentsAccessTest.java:118,140` |
| 3 | Possible transitions | yes | `F/TransitionRunner.java:233-281`; `FT/PossibleTransitionsTest.java:99` |
| 4 | Transition in the commit | yes, with L3-2 | `S/IdentityTrailers.java:116,424-436`, `S/Attestation.java:140`; `FT/OperationTrailerTest.java` |
| 5 | ADR 0016 and documents | yes | `doc/adr/0016-*.adoc:44-180`, GDR-FORMS-5, -7, GDR-STORE-13 |
| 6 | Person fields on every path | yes | `FT/PersonFieldPathsTest.java:209-345`; `completionWrittenInOrder` is gone |
| 7 | Corrections of PLAN-14 | yes | `F/OutputCheck.java:228`, `git-forms/doc/extending.adoc:222,298`, `F/Deadlines.java:470`; `FT/OutputCheckTest.java:427-458` |

## Three-layer analysis

One read-only leaf (level 3; one landing, one leaf). By reading: no build, no test run. The orchestrator re-read the
findings L3-1 to L3-5, L2-1 to L2-3 and L1-1 at their lines. Verdict: layer 1 two infos; layer 2 two minors, one info;
layer 3 one major, one minor, three infos. No blocker, and every write path of `DocumentTransitions` asks the rights the
owner's decision names, before the verifier and before any write.

- **L3-1 major** (the scope the documents state, not a deviation of the code): the right of a state is asked for calls with
  edits only (owner, 2026-12-23; `F/TransitionRunner.java:291-293`). `git-forms/doc/design.adoc:1357-1366` limits the
  consequence to a draft "filled in an earlier state". It is wider: state `draft` has `right: edit`, `submit` has none; a
  user without `edit` writes a draft through `StoreWriter.draft` and performs `submit` without edits, and the content is saved
  with no check asked. The same holds for `complete` (the part comes from the draft) and for a right revoked meanwhile.
  "Discard the draft when the state changes" does not help there, and `usage.adoc:265` ("the right a caller needs to
  change the content") claims more than holds.
- **L3-2 minor, with a false claim:** two `finalize` transitions A and B with the same `from` and `to`: after A saved and its
  finalize failed, performing B resumes it (`F/TransitionContext.java:221-224`, `enteredFrom` :306-329 compares only the
  `from` state). The save commit says `Transition: A`, the version commit `Transition: B`, and only B's right and step-up are
  asked. The Javadoc `F/DocumentTransitions.java:109-110` ("a state reached by another transition ... is not resumed") does
  not hold there. The predicate is older than #212; the four-eyes rule of PLAN-16 will read these trailers.
- L2-1 minor: no test passes edits to `complete` or `reopen` in a state with a right (`F/TransitionRunner.java:205-206`; code
  correct).
- L2-2 minor, with a false claim: `ST/AttestationTest.java:41-43` says it has a test per reserved key, `Transition` and `Stage`
  included; it has none for these two. The shared check is tested in `ST/IdentityTrailersTest`. No test lists either key in
  `commit.required-trailers`.
- L3-3 info: an id or stage name refuses U+202A to U+202E only (`F/Workflow.java:710-713`), not U+2066 to U+2069, U+200E,
  U+200F, U+061C; its Javadoc (:697-699) says "a bidirectional formatting character".
- L3-4 info: a stored state the workflow does not declare (renamed) has no right, so edits stay open
  (`F/Workflow.java:774-777`).
- L3-5 info: `git-store/doc/design.adoc:1543-1544` names `IdentityTrailersTest` as a test of `git-forms`.
- L2-3 info: no test runs a transition with an `initial` other than the first state.
- L1-1 info: the application's test-note file marks no state `finalized`, so its `test-note.release` is a save without a
  version. For the carry note to Audit Notary.
- L1-2 info: deliverable 2 said "saves and draft saves"; `git-forms` cannot gate a draft written through `StoreWriter`. The
  requirement follows the owner's decision.

## Conformance

No broad catch or throw, no git read outside `RepositoryReader`, no pseudonym or kind in a detail, no test reads a document,
no dependency, no `.github` change. ADR 0016:22-24 tells how the two files were before; accepted as the context of a decision.

## Run report leads

Confirmed: the features, the decisions taken without asking, `finalizes`, one call per distinct right, the resumed finalize
asking its own right only. Refuted in part: "no bidirectional character" (L3-3); `AttestationTest` as a test of deliverable 4
(L2-2); the reach of the draft gap (L3-1). Not checked: fail-first runs, coverage, build times.

## Routing (consolidating)

- PLAN-16 deliverable 8: L3-1 (the owner decides the behaviour) and L3-2.
- PLAN-28 deliverable 6: L2-2, L3-5 (`git-store` test and document).
- Stay here: L2-1, L2-3, L3-3, L3-4, L1-2. L1-1 goes to the Audit Notary carry note.
- Closed by this landing: PLAN-14 L3-1, L1-2, L3-2.
- Run residue for `/land-spec`: `verify` hit its learned 1000 s bound again; #214 already holds that finding of PLAN-26.

## Metrics

Tokens unknown. 67 files, +4536 / −579.
