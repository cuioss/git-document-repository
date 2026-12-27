envelope_version=1
sender_type=plan
sender_id=rb-46-refused-matches-and-anchor-notes
epic=libraries-iteration-2
kind=landing
created=2026-12-27T16:33:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-46-refused-matches-and-anchor-notes
epic=libraries-iteration-2
pr=#276
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# Landing: PLAN-46 refused matches and anchor notes

## Deliverables

One pull request: #276, merged through the merge queue as `12ca8979`. Worktree removed, branch pruned, `main` pulled.

1. **A refused match is reported at its field also in the check of mandatory fields.** Done. `MatchBudget.apart`
   collects the refusals of a validation of a sub-value and `refuseBelow` records them at every place the value lies
   at; `SchemaFields.named` follows a segment that is no canonical index as a property name
   (`SchemaResources.itemIndex`). Tests in `RefusedMatchLocationTest` (the three effects, one through a stage
   completion); all failed against the unfixed main sources.
2. **Anchor notes have a limit of their own.** Done, by the owner's answer (own limit, 1,000,000). `GitNotes.notes`,
   `GitNotes.MAX_NOTES`, a measured `GitNotes.write`; `AnchorNotes.notes` reads through it. Tests `GitNotesLimitTest`,
   `AnchorNotesLimitTest`, `AnchorEngineTest.notesAtTheirLimit`, `.notesAboveTheirLimit`,
   `.keptProofOfAnotherTipDroppedAtTheLimit`.
3. **Tests PLAN-35 left out.** Done: `CloneReaderTest.treeAboveTheBoundIsAReadFailure`,
   `ListDocumentsTest.treeAboveTheBoundInTheHistory`, the notes tests, `OversizedTreeTest.ownCommitRefused` (draft
   kept, no `refs/applying/`), the helpers of `TreeBoundTest` declare `IOException`.
4. **Documents.** Done: requirements of `git-core` and `git-store`, design and usage of `git-core`, `git-store` and
   `git-forms`, ADR 0006, two quality-report lines, `AGENTS.md`, four Javadoc comments.

Every "Done when" is met as written. Sonar at the merged head `037f443c`: 0 open, quality gate OK, coverage of new
code 97.5 %. The last `verify -Ppre-commit` at that head was green and rewrote nothing.

## Hypotheses

- "No other caller hands the validator a node with a pointer of its own": confirmed. `DataNode.at` had the one caller
  in `EvaluatedLocations`; the validator (`dev.harrel:json-schema` 1.9.1) wraps every node again as a root, so the
  pointer was lost by design. `DataNode.at` is removed.
- "The notes are read with the bound of a branch tree they are not written with": confirmed at `458e3c72`
  (`AnchorNotes.notes` over `RepositoryReader.treeWalk`, `GitNotes.write` over JGit's `NoteMap` without a bound).

## Findings

- JGit 8.0.0 `AnyObjectId.hashCode()` is one 32-bit word of the id (checked with `javap`; the release has no sources
  jar). The notes were kept in hash maps, before this change too, and the names of a notes tree are chosen by whoever
  writes it: 250,000 ids of one hash took minutes. The notes are now kept in ordered collections
  (`GitNotesLimitTest.idsOfOneHash`). Two builds ended as `timeout` before a thread dump showed the cause.
- A due check at the limit obtained a proof, kept it, and failed the write for good (found by the review agent of
  gate 2). It is now `REFUSED` before a proof is asked for.
- The first Sonar analysis failed the quality gate on coverage of new code (73.8 %) with 0 findings; three tests
  brought it to 98.6 %.

## Decisions taken without asking

- `DataNode.at` removed instead of kept beside the new way.
- A refusal inside a value that lies at several places is recorded at each of them.
- A validation apart inside another one is an `IllegalStateException` (none exists; it would record at a wrong place).
- The limit of a notes tree counts the entries that are no note apart, with the same number.
- The refusal of a write above the limit is `FAILED` with `TreeTooLargeException`; of a due check `REFUSED` with the
  detail `<notes reference>: 1000000 notes, the most of a notes tree, nothing is anchored`, a new detail of
  `StoreWriter.anchor()`.
- New public members of `git-core`: `GitNotes.notes`, `GitNotes.MAX_NOTES`. New public fixtures of `git-testing`:
  `MalformedObjects.fanOutTree`, `noteLeafTree`.
- Files outside the expected surface: `git-testing/.../MalformedObjects.java` and its test,
  `git-core/.../TreeTooLargeException.java` (Javadoc), `git-core/doc/usage.adoc`. Named in the pull request body.
- Executor skew at setup: executor 0.1.2338 against lane 0.1.2351, 13 apart. Stopped as the runbook says; the user
  answered "regenerate", and the executor was regenerated.
- Review finding "readers of another version cannot read more than 200,000 notes": not changed (modules released
  together, no release yet, documents state the current state). The reviewer withdrew it.
- Review finding "a rollover does not drain the earlier repository": documented, not built. The owner's answer for
  this plan was the limit and the refusal.
- Commits no formal review saw: `037f443c` (the fixes of the review). CodeRabbit was at its rate limit for a review of
  that head; it checked the commit in its answer on the pull request and accepted all three points, and `resolve`
  marks it `review_complete_after_handling`. Sourcery reviewed nothing (monthly allowance used up).
- The assumed pull request number `#276` in the two quality-report lines was the number the pull request received.

## Questions asked

- Deliverable 2, how to bound the notes: answered "Own limit, 1,000,000".
- The executor skew: answered "regenerate".

## Residue

- `VerifyAnchors` reads the notes of every notes commit, so its work grows with the square of the number of proofs.
  It was so before; the bound of 200,000 hid it. Documented in the design and usage of `git-store`, not changed.
- Every note write measures the whole notes tree it wrote, and a due check reads the whole notes tree several times.
- A repository at its notes limit stays there: nothing drains or continues its anchoring elsewhere, and a due
  checkpoint is still made and stays without a proof. A follow-up would decide whether a later repository of the alias
  may anchor the subjects of an earlier one. CodeRabbit offered an issue for it; none was opened.
- A due check that reaches the limit while it anchors several subjects still obtains one proof it cannot publish.
- `AnchorNotesLimitTest`'s store test of an aliased subtree hangs instead of failing against the old `AnchorNotes`
  (the hash maps above), so only `verifiesAboveTheBoundOfABranchTree` was seen failing there.
- Runbook: its Sonar list could name the coverage of fixtures in `git-testing` main sources (new fixture methods are
  new code to cover); the first analysis failed on them.
