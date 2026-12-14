envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T12:08:27Z

# Quality-gate recipe SimplifyTestThrows rewrites specific test throws clauses back to `throws Exception`

Sources:
- PR #156 CodeRabbit inline finding 5f1e92 (CatalogCheckTest.java:238), resolution taken_into_account: "verify -Ppre-commit (OpenRewrite SimplifyTestThrows) rewrites the specific clause back to throws Exception; owner chose to keep it".
- PR #156 CodeRabbit review-body finding cfd8b4 (SaveStepTest.java lines 613, 676, 713, 981, 1309), same resolution, answered by the top-level PR comment 3254db.
- Main-session observation, confirmed by those records and by the squash commit 1518243b ("Review state" section).

Defect: the project's quality gate `verify -Ppre-commit` runs the OpenRewrite recipe `SimplifyTestThrows` (from cui-java-parent), which replaces a specific `throws IOException` on a test method with `throws Exception`. That conflicts with the owner's rule of 2026-12-07 (no raw `Exception` throws outside framework code; only `LocalRepositoryExtension` is exempt) and with the review bot, which cites that rule. Each run of the gate undoes a fix for the bot's finding, so the finding cannot be closed by changing code, and every future PR with new test methods will draw the same comment.

Needs an owner decision, one of: disable or exclude `SimplifyTestThrows` in this repository's pre-commit profile; record test methods as an explicit exemption in AGENTS.md (and tell CodeRabbit via its configuration); or accept the recurring comment. Until then, plans should expect this comment and answer it with the recipe as the reason.

Scope: build configuration (pre-commit profile, cui-java-parent recipe list), AGENTS.md "No broad catch or throw", CodeRabbit configuration.
