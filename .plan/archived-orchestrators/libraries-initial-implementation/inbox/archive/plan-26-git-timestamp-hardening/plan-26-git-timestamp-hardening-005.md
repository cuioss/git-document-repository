envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:05:22Z

# Candidate lesson: the build wrapper cut off the whole-tree `verify -Ppre-commit` at its learned timeout

Source plan: plan-26-git-timestamp-hardening (observed with the `plan-marshall:build-maven:maven` failures; the later hand-backs were prescribed and are not themselves the candidate).

## What happened

At 09:08:46Z (TASK-1) the per-task quality gate `verify -Ppre-commit` was stopped by the build wrapper at its learned timeout of about 302 s. The work log says: "status timeout, 1677 tests passed, no verdict, tree unchanged". The wrapper then resolved the gate to `execution_tier=orchestrator` (learned whole-tree time 693 s, module git-timestamp unmeasured). From then on every task handed `verify:quality-gate` back to the orchestrator. On this repository the whole-tree pre-commit run with tests takes longer than the default learned timeout: a five-module Maven reactor that includes ConcurrentWritersTest and a child-JVM transport test.

## Candidate rule

For a whole-tree `verify -Ppre-commit` on this repository, do not rely on the wrapper's default learned timeout. Pass an explicit wrapper timeout that covers the measured whole-tree duration, and run it once at the orchestrator tier. A run that times out returns no verdict, so it is neither a pass nor a fail, and it should not be retried with the same timeout. Option for the epic: seed the learned duration for this command so the first per-task attempt routes to the orchestrator tier at once.
