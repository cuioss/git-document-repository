envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:48:00Z

# Candidate lesson: a refusal added by a fix needs a test for the legitimate input beside it

Source: plan-16-directory-login-lifecycle, code-review Q-Gate rounds 1-11.

Fix batches repeatedly produced the next review round's blocking finding. A refusal added to close one reported
case regressed a legitimate input, for example a quoted `#` inside a YAML value was refused as if it opened a
comment. The regression was only caught by the next full review round.

Suggested rule: every correction that adds or tightens a refusal ships with a test of the nearest legitimate input
that must still be accepted (the positive control), next to the test of the refused input. A fix task is not done
until both exist.
