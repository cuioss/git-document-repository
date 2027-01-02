envelope_version=1
sender_type=plan
sender_id=rb-64-review-of-one-revision
epic=libraries-iteration-2
kind=landing
created=2027-01-02T06:23:12Z

```landing-facts
schema=landing-facts/1
plan_id=rb-64-review-of-one-revision
epic=libraries-iteration-2
pr=#317
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=6
review_body_findings_handled=6
sonar_open_new_issues=0
```

## Deliverables

All six are merged with #317 (`e619ba7c`). Each "Done when" stands in the body of the pull request with the test that
holds it. #313 (`436cda02`) repaired a compile break of `main` first: a new snapshot of `workflow-core` gave `Unit` the
component `startsAt`.

## Hypotheses

- The engine runs a call of a unit a library ships, with an argument, and gives the state of the caller while it is
  open: confirmed by a run, `ReviewUnitTest` and `ReviewTest#stateOfTheDocument` (`ReviewTest.java:423`).
- A guard atom reads the status and the records at the tip of the attempt without a read of the history: confirmed by a
  run of `ReviewTest`. `ReviewUnit.Independent` (`ReviewUnit.java:256`) and `ReviewUnit.Enough` (`:275`) read the record
  `Subject` (`:161`) of the attempt.
- A premise of the spec was false: the old rule compared blob ids (`TransitionGuards.sameDirectory`), so the completion
  of a stage did count as a change. The revision leaves it out.

## Findings

- CodeRabbit: three reviews, 19 threads and 6 findings in the bodies. All fixed but one. Declined, and accepted by the
  reviewer: a file pushed onto `main` past the library enters the version with the merge. Who may push there can write a
  whole version; `VerifyFourEyes` reports such a version where the workflow asks an approval. It is a documented limit.
- Two agent reviews before the pull request and two of the fixes of the review found one blocker and four major points,
  all handled.
- Sonar: 0 open at the merged head, quality gate OK. Nothing was dismissed.
- Sourcery refused the size of the change (optional reviewer).

## Decisions taken without asking

- An approver may finalize. An open request for changes blocks the finalize also with no approval asked.
- Exactly one state of a unit calls the review, and such a unit finalizes in no other way. The act `save` of a finalized
  state must reopen.
- A document in review follows its unit when the unit adds or drops the call or asks another number of approvals.
- A reopening deletes all records when no content was saved since the last version, else the approvals only. The list of
  persons who saved survives an unfinished finalize.
- A finalize that changes content in its own call is refused while a request for changes of any revision stands.
- A refusal on the clone, for the named commit or for the conditions of the review, is asked again after one fetch.
- A resumed finalize is refused as `MISMATCH` when the tip holds another output than the library generated.
- A finalize that only completed an earlier one is repeated once in the same call.
- `document.yaml` enters the revision by its data, without `gdr.kind` and without its mode. The reviewed commit need not
  be the very tip.
- `VerifyFourEyes` reports a request for changes that was removed or rewritten past the library, and does not count an
  approval brought back after its removal. A version commit that names no transition is judged with `-`.
- The finalize of `document.review` always requires identity verification. `possible` asks the rights first, then the
  review. The prefix `gdr-` of an id is reserved.
- No reviewer saw `8b48ea9b` and `ec28ddb6`. They fix the findings of the last review in two documents and one Javadoc
  comment and change no code. The last full gate ran on `8b48ea9b`; `ec28ddb6` adds a line break in a document.
- The executor was 0.1.2369 and the lane 0.1.2373, which the runbook allows.

## Questions asked

- What the default unit does: it calls the review with 0 approvals, and `approved` has `save`, which reopens.
- Who names the access rights of the acts: the calling unit, one clause per act; an act without one is open.

## Residue

- A change of the configured stages changes the revision of documents that hold the part, so their approvals no longer
  count. The spec fixes that form of the revision; it is documented only.
- One case of a retry is left: an earlier finalize is completed and a later save is not finalized. The retry is then
  `TRANSITION_REFUSED`.
- No test covers the output check of a resumed finalize for a numbered kind.
- Runbook: `build_server cancel` must run from the worktree. Waits for an exclusive build of another session reached
  2684 s. Some Sonar findings (the size of a class among them) appear only in the first analysis. The ids of
  `--disposition` count over all reviews of the pull request.
