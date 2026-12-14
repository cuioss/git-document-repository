envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:35Z

# Candidate lesson: task descriptions carry structural tokens not in the outline

- Source: Q-Gate finding c584a3, phase 4-plan, severity warning, resolution accepted
- Component: plan-marshall:phase-4-plan (description drift check)

The tasks carried finding hashes, line numbers, file counts and quoted source text that the outline did not hold. All
came from verifying the outline Q-Gate findings against the sources; no outline figure was altered.

Candidate rule (for the orchestrator to judge): the drift check fires on deliberate additions sourced from verified
outline findings; either the check should recognise tokens from resolved outline findings, or the outline should be
updated with them.

Resolution in run: accepted as deliberate additions.
