envelope_version=1
sender_type=plan
sender_id=rb-61-lost-answer-repeats-nothing
epic=libraries-iteration-2
kind=landing
created=2026-12-30T19:13:27Z

```landing-facts
schema=landing-facts/1
plan_id=rb-61-lost-answer-repeats-nothing
epic=libraries-iteration-2
pr=#305
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# Landing: PLAN-61 A repeat after a lost answer repeats nothing

## Deliverables

All five landed in one pull request, #305, merge commit `4cbf983f` on `main`.

1. Finalize after a lost answer completes its version (`DocumentFinalization`; `FinalizeRepeatTest`, 21 tests).
2. A save after a lost answer finds its commit (`SaveStep.Attempt.formerSave`, `SaveTrees`, `SaveAttempt`;
   `LostAnswerSaveTest`, 12 tests).
3. A numbered entry is created once (`FormerEntry`, `EntryUnderDraft`, `TransitionStep`, `TransitionGuards`,
   `TransitionSave`; `LostAnswerNumberingTest`, 13 tests), on a `main` that holds PLAN-59 (#302).
4. Signature verification by commit id (`SignatureVerification.verifyCommit`; `SignatureVerificationByCommitTest`,
   11 tests).
5. Documents: GDR-STORE-3, -5, -6, -14 and GDR-FORMS-9 with design, storage-engine concept, usage guides, module
   reference, Javadoc, and the `*Fixed:* #305` lines of `doc/quality-report/git-store-save.adoc`.

Final head `61d901ec`: `verify -Ppre-commit` green with no rewrite (6619 tests at the head before the last merge of
`main`), CI green on Java 25 and 27, Sonar 0 open findings, quality gate OK, new coverage 82.9 %.

## Hypotheses

- Refuted: the spec's premise that the version commit of a numbered entry carries no `Source-Commit`. It does; the
  repeat of a finalize is recognised by it for both kinds.
- Confirmed by failing tests before each fix: a version push with a lost answer wrote a second version commit on the
  repeat; the edited repeat of a new numbered entry created `R-002`.

## Findings

- CodeRabbit reviewed twice (heads `567b447c` and `25cfbe1a`): 10 threads and 2 body findings, all fixed, answered and
  resolved. They were real gaps of the repeat path: the repeat answered a commit of another transition, overwrote a
  change somebody made since, wrote into a frozen entry, allocated a second number after the entry file was deleted,
  and refused before the clone held the unanswered save.
- `review-gate` counted the 2 body findings as I did. It held two fixed threads as `thread_concern_remains` until the
  reviewer confirmed the commits in the thread.
- Sonar listed S6539 (class dependencies of `TransitionStep`), S4449 and S1192 on lines the local builds passed; all
  fixed in pushed commits, none dismissed.

## Decisions taken without asking

- The repeat of a save answers the commit of the former save; rights are those of the `from` state.
- A plain repeat with expected blob ids whose file somebody else changed is `Conflicting`; a file put back to the
  loaded blob is as expected.
- A self-loop finalize of an unchanged state returns the existing version (two existing tests changed).
- New SPI member `SaveStep.Attempt.deleted`; `onlyTheStep` of `SaveAttempt` relaxed for the repeat.
- A repeat of another transition is `TRANSITION_REFUSED`; a changed file of the entry is passed-on `CONFLICT`; an
  entry in a frozen state takes no draft change and an unchanged repeat writes nothing into it; a repeat whose entry
  lost its `document.yaml` is passed-on `MALFORMED`.
- The allocation pre-check fetches once before it refuses a new entry that has a draft.
- Merged on `review_complete_after_handling`. Commits no reviewer reviewed as a whole: `32568adf`, `5ebe6164`,
  `55d6a2ee`, `9195506b`, `b748f350` and the merge of #307 `61d901ec`. CodeRabbit verified `32568adf` and `55d6a2ee`
  by inspection in their threads; a fresh agent reviewed `bececc69..9195506b` and found no defect.
- `main` was merged three times (#302 with conflicts in `TransitionStep` and `TransitionSave`, #306, #307 with one
  conflict in `git-forms/doc/design.adoc`).

## Questions asked

- One: what a finalize returns when the state is already the newest version. Answer: return that version.

## Residue

- An ordinary (not numbered) document's state-changing transition repeated after a lost answer is
  `TRANSITION_REFUSED`, since the status already moved; the caller reads the document.
- After two lost answers in a row, a change somebody made between them is not told from the caller's own.
- A repeat through another clone has no record of the former save (the record lives in the clone and ends with the
  draft).
- A draft whose entry lost its file stays refused until the draft is discarded.
- An unchanged repeat into a frozen entry skips the step's guards of the attempt, including the reviewed-commit check
  of a call that names one; the first call passed them.
- Mode-only changes of a file are not seen by the conflict check of the repeat.
- Test gaps: `FAILED` of a push in `git-forms`, a second lost answer, the exception path of `saveWith`, the pre-check
  path of a rollover without a fetched closing record, an unchanged repeat on a deleted entry file.
- Sourcery did not review: its monthly allowance was used up.
- Runbook: every full build waited in the build queue; CodeRabbit's check read `skipping` on every head after the
  second review, with the account rate limit as the cause.
