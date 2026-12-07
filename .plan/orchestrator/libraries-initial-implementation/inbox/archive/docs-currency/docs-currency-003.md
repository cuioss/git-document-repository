envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T20:41:36Z

# Candidate lesson: functional-review rubric has no rule for an operator-sanctioned scope extension

Signal source: Q-Gate finding ebf71f (6-finalize, functional-review, unrequested_change at git-directory/doc/usage.adoc),
resolution accepted.

## Observation

At the round-2 review question the operator chose "Also fix the verified guide items" (decision log b9ec3e), so
commit 923253b edited three guides that PR 109 had added and that no outline deliverable declared. The functional
review then graded each of those edits as a blocking unrequested_change (verifier decision 4a1262: may_close=false,
"3 blocking unrequested-change findings (the three guides the operator chose to fix)"). The closing full round did the
same again (decision 8f240e: "blocking under the rubric, which has no rule for an operator-sanctioned scope
extension"), and the step could only close by accepting the findings on the operator decision (93bbdf), i.e. an
operator close.

## Candidate rule

The functional-review rubric (and its verifier) should read operator scope decisions recorded for the run and grade an
edit that stays inside a recorded operator-sanctioned scope extension as in-scope (or advisory), instead of blocking;
alternatively the scope decision should amend the outline deliverables so the edit is declared. Without that, every
later round re-grades the accepted items blocking and each closure needs the operator.

## Evidence

- Q-Gate findings ebf71f, 6fafd5, b49ad6 (round 2 delta) and ad2762, 794cd2, 534999 (closing full round), all accepted
  on the operator decision.
- Decision log b9ec3e, 4a1262, 8f240e, 93bbdf.
