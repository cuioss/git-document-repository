envelope_version=1
sender_type=plan
sender_id=plan-22-domain-terms
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T08:30:00Z

## A fix committed during a review round discarded the round

During finalize the functional-review author ran a full round at 69b3ec92 and found D1.R1
(`SaveStep.java:45` said "release" for finalize). The fix 874add88 was committed while the round
was still running, so HEAD moved under the round; the round was discarded and re-run from Step 1
by the same author. The functional-review step cost 570K tokens, the largest single finalize
dispatch, and 6-finalize (2.18M) outspent 5-execute (2.02M).

Candidate: hold fixes until the review round returns, or let a round whose only change is the
fix of its own finding continue as a delta instead of restarting.
