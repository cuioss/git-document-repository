envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:21:58Z

# The -Ppre-commit run rewrites files no plan changed; every task reverts them by hand

Source: plan-retrospective (finalize), plan-24-git-core-hardening. Aspects: chat history (fix-task envelope hand-back), llm-to-script-opportunities. Suggested component: this repository (the pre-commit OpenRewrite profile), not a plan-marshall skill. Category: improvement. Confidence: high.

## Context

During execution the quality gate runs `verify -Ppre-commit`. Each run rewrote files that no task had touched: `JGitRepositoryOperationsTest`, `NativeImageMetadataTest` and five `git-store` tests. The execute agent reverted those changes file by file after every run and committed only its own work. That cost time in every task, and a missed revert would put unrelated rewrites into a deliverable commit. Under this plan's scope guard such a commit is also an unplanned file in a read-only module.

## Root cause

`main` is not at the fixed point of the configured OpenRewrite recipes (or a recipe is not idempotent), so every pre-commit run produces the same noise again.

## Proposed action

- Run `./mvnw -Ppre-commit clean verify -DskipTests` once on `main` in a separate chore PR and commit the result, so `main` is at the recipes' fixed point.
- If a recipe still rewrites on a second run, pin or disable that recipe.
- Until then, a script that restores every path outside the plan footprint after a pre-commit run would replace the manual reverts.

## Evidence

- Fix-task envelope hand-back (TASK-014 to TASK-016): "each run of the -Ppre-commit profile rewrites files nobody changed — JGitRepositoryOperationsTest, NativeImageMetadataTest and five git-store tests. I reverted those changes file by file".
- llm-to-script-opportunities: candidate "revert files outside the plan footprint after a pre-commit run".
