envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:29:43Z

# Candidate lesson: PLAN-27 spent 7.15M tokens against a 2.5M ceiling; whole-tree builds per task and simplify re-fires drove most of it

Source: plan-retrospective of plan-27-forms-stages (plan-efficiency and log-analysis aspects), metrics.md generated 2026-12-01T18:26:44Z, script cost roll-up of the plan's script-execution log.

## Observation

- Budget: scope multi_module, change type feature. The anchor is a warning at 1.5M tokens / 120 min and an error at 2.5M / 180 min. Observed: 7,153,661 tokens (n=5/6 phases, 1-init unmeasured), 128 min worked, 6h46m wall (5h27m idle). 6-finalize alone holds 3.89M tokens (54%), and that row is still a floor because the phase was not closed.
- Builds: 67 build-maven calls owned 72% of all script time (7,021,770 ms, about 117 min). Every implementation and test task ran the full quality gate or a whole-tree `verify` (2541 to 2775 tests each), and the manifest appended the resolved gate command to 10 task verification lists (decision 98ba21).
- Finalize re-fires: finalize-step-simplify fired 12 times, 11 of them with 0 edits, because each loop-back re-ran it even when only tests or docs changed. code-review fired 9 times and functional-review 10 times.
- The earlier candidate-lessons cover why the review rounds happened (001, restore design) but not their cost.

## Candidate rule

For a git-forms-only plan, run the per-task gate as `-pl git-forms -am` and keep one whole-tree `verify` at the deliverable or phase end, instead of a whole-tree verify per task. Size the epic specs for a 5-deliverable feature at about the multi_module anchor, and when a loop-back changes only tests or docs, consider whether simplify and the full review rounds need to re-fire (classify for the workflow owner).
