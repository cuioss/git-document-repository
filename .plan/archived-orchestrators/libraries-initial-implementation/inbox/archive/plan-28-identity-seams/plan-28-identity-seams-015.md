envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:21:51Z

## Candidate: a staged spec's read-only module constraint contradicted its own repository-wide sweep

**Signal:** orchestrator-reported event; work log 10:06:37Z records TASK-7 writing `git-core/src/main/java/de/cuioss/git/document/core/GitResult.java`.

**What happened:** The plan spec declared git-core read-only for this plan, and also required an identity-term sweep over every `src/main` tree. The sweep found a Javadoc occurrence in git-core's `GitResult.java`, so satisfying one constraint broke the other. TASK-7 made the Javadoc edit in git-core. Refine had already met a similar conflict (git-timestamp read-only vs `Rfc3161AnchoringTest`, REFINE:8 at 07:41:59Z) and resolved it with the operator, but the git-core case was not caught at refine or outline.

**Possible rule:** when a spec lists modules as read-only and also requires a sweep, refine (or the epic spec review) should run the sweep pattern against the read-only modules and either exempt them from the sweep or lift the read-only constraint for doc-only edits, stating which. The two constraints must be reconciled before execute, not by the executing task.

**Classification:** left to the orchestrator (epic spec-authoring lesson: likely relevant to other staged specs in this epic that combine read-only modules with sweeps).
