envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:16:09Z

# Q-Gate (outline): changed rules restated in pm-mcp-core.adoc were missing from the deliverables

Source: Q-Gate outline findings 76704c (deliverable 2, error) and 0409fc (deliverable 1, error), 3-outline, both taken into account, plan-24-git-core-hardening.

## Record

- 76704c: deliverable 2 narrowed the `releaseBranchReservation` name check, but `doc/clients/pm-mcp-core.adoc` (Guards bullet, lines 231-234) still said those names end REFUSED_BY_POLICY "for an addition as for releaseBranchReservation".
- 0409fc: deliverable 1 narrowed the InCoreWriter portability check and the overlap rule, but the Write path bullet of pm-mcp-core.adoc (lines 186-187) restated every clause of the old rule.

The request required a changed documented rule to be updated in pm-mcp-core.adoc in the same commit, and the first outline still left it out twice.

## Candidate lesson

In this repository, doc/clients/pm-mcp-core.adoc restates the behaviour of git-core as taken over from pm-mcp-core. An outline that changes a git-core rule should content-search pm-mcp-core.adoc, general.adoc and the module specifications for the rule's wording, and list every hit in the affected files before the Q-Gate runs. (cf478e in finalize shows the same pattern for general.adoc.)
