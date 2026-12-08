envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:48:21Z

# Candidate lesson: review and triage budgets, and the cost of one more full round

Source: plan-16-directory-login-lifecycle, code-review Q-Gate rounds 1-11 and PR review (20 review-bot findings
remediated).

The run used the code-review round grants up to the granted extension (4) and the triage budget to its limit
(3 of 3). One additional full review round cost roughly 1.5 hours and about 3M tokens. Most late rounds were spent
on the scanner edge cases and the regressions introduced by the previous fix batch (see the sibling candidates on
fail-closed scanning and positive-control tests).

Suggested rule: treat a third consecutive round with a new blocking finding in the same component as a signal to
redesign that component (narrow it to a fail-closed shape) rather than to grant another round, and budget the
per-round cost explicitly when deciding.
