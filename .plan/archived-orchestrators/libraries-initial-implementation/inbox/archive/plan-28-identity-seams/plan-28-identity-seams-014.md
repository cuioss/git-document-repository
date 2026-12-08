envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:21:43Z

## Candidate: a simplify re-fire edit was reverted by the review-commitment reconciliation

**Signal:** orchestrator-reported event of this run; finalize-step-simplify ran twice (work log 10:15:42Z and, after the TASK-8/TASK-9 loop-back, 10:58:41Z).

**What happened (as reported by the orchestrator):** on the second firing of finalize-step-simplify, after the review-fix loop-back, the simplify step made an edit that the review-commitment reconciliation then reverted. Two finalize mechanisms acted on the same code in opposite directions: simplify changed code that a review response had already committed to, and the reconciliation restored the committed state. The net effect was zero, at the cost of an edit and a revert.

**Possible rule:** on a re-fire after a review loop-back, simplify should treat the lines a review response committed to (the fix commits of resolved pr-comment and sonar findings) as fixed and leave them alone, or the reconciliation should run before simplify and feed it the protected set. Either way the two steps need a shared notion of committed lines.

**Classification:** left to the orchestrator (plan-marshall finalize tooling). The plan logs do not record the edited file; the orchestrator holds the detail.
