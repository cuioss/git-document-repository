envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:15:45Z

# Q-Gate: stale REFUSED_BY_POLICY row in general.adoc after a narrowed release rule

Source: Q-Gate functional-review finding cf478e (6-finalize, error, fixed in commit acd0600), plan-24-git-core-hardening.

## Record

The REFUSED_BY_POLICY row of `doc/specification/general.adoc` (lines 273-275) still listed HEAD, @, a leading -, a .lock component and a refs/ name as refused for a reservation release. After deliverable 2, `releaseBranchReservation` refuses only a name for which `refs/heads/<branch>` is not a valid reference name.

## Candidate lesson

The outline Q-Gate had already caught the same rule repeated in pm-mcp-core.adoc (76704c). The general.adoc outcome table was a third copy that no deliverable listed. When a rule is narrowed, content-search every document for the rule's wording and for the outcome name (here REFUSED_BY_POLICY) before the outline freezes.
