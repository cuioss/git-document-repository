envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:43:33Z

# Candidate lesson: two baseline drifts of origin/main during execute loop-backs

Source: process observation; work log [ERROR] lines at 2026-11-30T20:54:39Z and 21:58:13Z (plan-marshall:phase-5-execute).

Observed:

1. Loop-back 1 (envelope 4): origin/main had moved by 2f6c4c6 (`fix(git-store): pin the release recovery and back off lost leases (#90)`). The merge-tree probe found 4 conflicting files, limited to derived `.plan/project-architecture/*.json`. Execute returned a drift TOON; the orchestrator re-dispatched and the next entry hit the fast path.
2. Loop-back 2 (envelope 5): origin/main had moved by 1aab93e (`chore(orchestrator-ledger): land ... ledger (23 paths) (#93)`), classified no_overlap (conflict_count=0, only `.plan/orchestrator` ledger paths). Execute still stopped before the task loop, as the dispatcher instructed for any drift; no task ran.

Both drifts came from sibling landings of the same epic (a parallel plan and an orchestrator ledger landing) and cost one extra execute dispatch each.

Possible rule: a drift classified no_overlap, or one confined to derived/ledger paths, could be absorbed in place instead of ending the execute envelope.
