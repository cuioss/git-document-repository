envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:30:04Z

# Candidate lesson: the plan's build time and finalize dispatches could not be measured from its own records

Source: plan-retrospective of plan-27-forms-stages (log-analysis, logging-gap and execution-context-dispatch-audit aspects).

## Observation

- Build time: the change-ledger was present and readable (16 rows scanned) but held no build row for this plan, while the script log records 67 build-maven calls. The build-time total is therefore `unavailable`, not a measured figure, and the plan-efficiency aspect cannot say how much of the run was build time from the ledger.
- Finalize dispatch: 8 finalize-scoped [DISPATCH] lines against 46 step completions (ratio 0.174, confidence low). Of 13 terminal finalize steps, 3 have token evidence of a dispatch and 10 have none either way. Only one 6-finalize dispatch-boundary row (138,625 tokens) was recorded against 3.89M finalize tokens.
- Every work-log line about a build also carried a WARNING that the build server is disabled and the build ran in process (72 warnings).

## Candidate rule

These are instrumentation gaps for the plan-marshall owner, not defects of this repository: the ledger should record a build row per build call, and every finalize review dispatch should write a dispatch boundary. For this project, decide whether the build server should be enabled or the in-process fallback declared intentional, so the 72 warnings stop reading as a fault.
