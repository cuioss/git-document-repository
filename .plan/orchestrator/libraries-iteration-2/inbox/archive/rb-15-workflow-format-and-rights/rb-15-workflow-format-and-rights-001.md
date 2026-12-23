envelope_version=1
sender_type=plan
sender_id=rb-15-workflow-format-and-rights
epic=libraries-iteration-2
kind=landing
created=2026-12-23T12:29:10Z

```landing-facts
schema=landing-facts/1
plan_id=rb-15-workflow-format-and-rights
epic=libraries-iteration-2
pr=#212
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=high
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# Landing: PLAN-15 workflow format and rights

Merged as `b78ba393` (pull request #212, one pull request, 67 files in `git-forms`, `git-store`, `doc/` and
`AGENTS.md`). The worktree is removed, the branch pruned locally and on the remote, `main` pulled. The pull request
does not touch `.github/project.yml`.

## Deliverables

1. **One workflow format: done.** `Workflow.parse` reads transitions by `id` (one starting with `gdr-` is `MALFORMED`),
   an optional `initial`, `step-up` in place of `verify-identity` on transitions and stage operations, an optional
   `mechanism` (`finalize` into a state marked `finalized: true`, else `save`; `intermediate-save` stays declarable),
   `notify: <team>/<role>` on a state (`Workflow.notify(state)`, never interpreted), keys starting with `x-` kept for
   the application, every other unknown key `MALFORMED`. Tests: `WorkflowFormatTest`, `WorkflowApplicationFileTest`
   (the application's test-note file, copied from Audit-Notary `724264a`, source named), `WorkflowStepUpTest`.
2. **Rights: done.** `right` on a transition, a stage operation and a state; `AccessCheck` / `AccessRequest` /
   `AccessResult`, asked before the identity verifier and before anything is written; `DENIED` is the new outcome
   `ACCESS_DENIED`, `UNAVAILABLE` is passed on, an exception propagates; a workflow with a right is refused without a
   check; `Attachments.attach` and `detach` ask the right of the state. Tests: `AccessCheckTest`,
   `AttachmentsAccessTest`.
3. **Possible transitions: done.** `DocumentTransitions.possible(caller, key)` returns
   `PossibleTransitions(state, editable, transitions)`, each entry `id`, `to`, `right`, `stepUp`, `finalizes`,
   `granted`. Test: `PossibleTransitionsTest`.
4. **Trailer: done.** `Transition: <id>` on every save and version commit of a transition, `Stage: <stage>
   complete|reopen` on every save commit of a stage operation, directly after `Actor`; `git-store` reserves both keys
   (`Attestation.operation`, five reserved keys in GDR-STORE-13 and in `commit.required-trailers`). Tests:
   `OperationTrailerTest`, `IdentityTrailersTest`, `AttestationTest`.
5. **Documents: done.** ADR 0016 with the placement table; GDR-FORMS-5 and -7, GDR-STORE-13, the outcome table of
   `general.adoc`; design, usage, extending, README and LogMessages of `git-forms`; design and usage of `git-store`;
   the identity concept (`step-up`, `Transition: approve` in the example) and the schema-driven concept; ADR 0005 and
   0009 follow the rename; the `git-forms` paragraph of `AGENTS.md`.
6. **Person fields on every path: done.** `PersonFieldPathsTest` (complete, reopen, a stale directory on both, the
   first save of a numbered entry with a departed pseudonym in its draft, a resumed finalize that asks the directory
   for nothing). `StageOperationsTest.completionWrittenInOrder` is deleted.
7. **Corrections of PLAN-14: done.** (a) `extending.adoc` names the name the `Stages` index keeps, that
   `Deadlines.contributor()` keeps none, and the annotation `gdr-title`; (b) `OutputCheck.check` refuses a document
   that records another kind as `MALFORMED` naming neither (`OutputCheckTest.otherKindRecorded`, seen failing on the
   sources of `9ec6ac77`; `noKindRecorded` for a document without the key); `VerifyOutput` stays the one exception;
   (c) the Javadoc of `Deadlines.Entry`.

Done when: `verify` green on Java 25 and 27 at every pushed head; `verify -Ppre-commit` green with nothing rewritten
at the final head `6d12648d` (4973 tests); its first run rewrote the formatting of 8 files of the change, none outside
the footprint (commit `98f3674a`). Sonar at the final head: 0 open issues, 0 hotspots, quality gate OK, coverage of
new code 98.0 %. Fail-first evidence: the application-file test and the other-kind test failed on the unchanged
sources; with `AccessGate.holds` always granting and the operation left out of the commit attestation, 19 of the 24
tests of deliverables 2 to 4 failed.

## Hypotheses

- PLAN-11 placed `state` under the reserved key `gdr`: confirmed, `Reserved.java:53` (`STATE_KEY = "state"`),
  read at `TransitionStep.readState`.
- Expected surface: confirmed, and wider in documents: `doc/requirements/git-store.adoc` and `general.adoc`,
  `git-store/doc/`, `doc/concepts/` (two files), ADR 0005 and 0009, `doc/README.adoc`.

## Findings

- **The application's test-note file finalizes nothing.** It marks no state `finalized`, so its
  `test-note.release` is read as mechanism `save` and writes no version. The application writes
  `- { name: released, finalized: true }` or `mechanism: finalize`. For the handover to Audit-Notary.
- **A draft filled in an earlier state is saved without the right of the later state** (CodeRabbit, review body,
  rated minor). A right is decided once per call. A call without edits that saves the caller's draft asks only the
  right of its transition or stage operation, so content a caller put into the draft while they held the right of
  state A reaches the document in state B when another caller moved it meanwhile. This follows the owner's decision
  of 2026-12-23 (the right of a state is asked for a call with edits); the behaviour is unchanged and now stated in
  `git-forms/doc/design.adoc`, _The time of the decision_. **Question for the owner:** should a transition or stage
  operation also ask the right of the state when the caller's draft holds content it will save?
- `complete` takes the stage's part from the draft, not from the edits of the call (`DraftStaging.stagePart`,
  documented): a test or caller enters a value of the part through a draft write before `complete`.
- Sonar listed one finding no local build showed: `java:S6880` (an `instanceof` chain that a pattern switch
  replaces), fixed in `c9fa89b0`.

## Decisions taken without asking

- `x-` keys are accepted at every mapping of the file (root, state, transition, deadline, stage, stage operation),
  not in a condition (`when`), which stays the library's closed language.
- A transition id and a stage name are tokens: at most 255 characters, no whitespace, control or bidirectional
  character, so the trailer holds them on one line. A stage name with a space is now `MALFORMED`.
- The transition key `name` is no longer read (an unknown key), as `verify-identity`: no migration before 1.0.
- `Workflow.notify(state)` returns `Optional<Membership>`; the form is exactly `<team>/<role>`.
- `PossibleTransitions.Entry.finalizes`, since a record component `finalize` clashes with `Object.finalize`.
  `possible`: one call of the check per distinct right; a denied right is `granted false`; `UNAVAILABLE` ends the
  query; `granted` covers the right of the transition only, `editable` the right of the state; a finalize left to
  resume is not listed.
- A check that returns `null` is the passed-on `FAILED`; a resumed finalize asks only the right of its transition;
  the same right on operation and state is asked once.
- `Attachments(writer, kind, schema, workflow, access)` replaces the three-argument constructor;
  `DocumentTransitions` keeps the six-argument one and gains one with the check; `Stage.Requirements(stepUp, right)`.
- ADR 0016 is titled "... placed by one rule"; the spec said "... by the WS-06 rule". The body names the workstream.
- The design and usage documents of the modules do not name the application (`AGENTS.md`); the test and the ADR do.
- Review: the trailer of history written before the reservation is left without a statement (no release and no tag
  exist; documents describe the current state); the outcome tables are not generated from the enum (no build step
  for documents, owner 2026-12-04).
- Not taken from the inbound sections: D1 and D5 of the descriptor-contracts finding, the owner question on
  `gdr-person`, `x-` keys in `kinds.yaml`. They stay open.
- CodeRabbit reviewed `c9fa89b0` and, incrementally, up to the final head `6d12648d`, so no commit went unseen. Its
  reply in one thread (11:20Z) led to `801b248d`.

## Questions asked

Three, on 2026-12-23, each answered with the recommended option: reserve both trailer keys in `git-store`; ask the
right of a state for calls with edits and for `attach` and `detach`; the key of a state mapping is `name`.

## Residue

- Executor behind the lane: executor `0.1.2312`, lane `0.1.2313` at the start and `0.1.2314` at the end (last number
  only).
- `review-gate` counted 0 review-body findings; the bodies held 3 (two architecture findings at 11:10Z, one
  "inline" finding at 12:06Z that was posted in the body only). Each is answered in a comment on the pull request.
- Sourcery refused the size (4,103 changed lines above its limit of 2,500); it is optional.
- CodeRabbit was rate limited when the pull request opened (two notices, 35 minutes); one trigger after the limit
  had passed started the review.
- `main` moved three times during the gates (#211, #214, #216); each was merged and the gates repeated. #214
  changed only the runbook `.claude/skills/land-spec/SKILL.md`.
- Two builds ended as `timeout` at their learned bounds (`verify -Ppre-commit` at 1000 s after the plan added about
  130 tests, `verify -Pcoverage` at 470 s while a review agent loaded the machine); both passed with
  `--timeout 2400`.
- One mistake of the run: a command chain stopped at a failed `grep`, so a gate build started on an unchanged head
  (16 minutes lost; no effect on the result).
- Left for a follow-up: the owner question above; pre-existing Sonar-shaped lines in touched test files that the
  analysis did not report.
