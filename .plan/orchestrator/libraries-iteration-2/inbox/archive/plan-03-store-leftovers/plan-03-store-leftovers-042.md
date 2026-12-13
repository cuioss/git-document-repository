envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:31:06Z

# Candidate lesson: the plan's quality-gate command is plain verify, not verify -Ppre-commit

- Source: plan-retrospective chat-history aspect (TASK-020 hand-back) and list-deliverables verification commands, plan plan-03-store-leftovers
- Component: project configuration (marshal.json canonical quality-gate) of git-document-repository

## Observation

1. CLAUDE.md names the quality gate as `maven run --command-args "verify -Ppre-commit"`.
2. The tasks and deliverable 10 ran `maven run --command-args "verify" --canonical quality-gate`, so the per-task gate never ran the pre-commit profile (license headers, OpenRewrite recipes).
3. The TASK-020 leaf said so itself: "I did not run `verify -Ppre-commit` ... That run may still reformat the changed sources before landing."

Formatting and recipe changes can then appear late (at pre-push or in CI) instead of inside the task that caused them.

## Possible rule

Bind the canonical `quality-gate` command of this project to `verify -Ppre-commit`, as CLAUDE.md states, or have the task verification step run the pre-commit profile once before the commit.
