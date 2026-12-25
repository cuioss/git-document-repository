envelope_version=1
sender_type=plan
sender_id=rb-10-messaging-inbox
epic=libraries-iteration-2
kind=landing
created=2026-12-24T15:16:26Z

```landing-facts
schema=landing-facts/1
plan_id=rb-10-messaging-inbox
epic=libraries-iteration-2
pr=#226
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

# Landing: PLAN-10 messaging inbox

Pull request #226, merged through the merge queue as `7f004e68` on 2026-12-24. Worktree removed, branch
`feature/10-messaging-inbox` pruned locally and on the remote, `main` pulled.

The call named no effort; the user set `/effort high` in the session before it.

## Deliverables

1. Module skeleton: done. `git-messaging-inbox` with its edges to `git-messaging` and `git-forms`, no third-party
   dependency beyond those every module has.
2. Inbox store and life cycle: done. `Inbox` (channel id `inbox`, `find(InboxQuery)`, `markDone`, `expire`, `erase`,
   `carryOpen`). `git-store` gained `DocumentCollection.Kind.PER_KEY` (GDR-STORE-29): one branch per readable key,
   starting empty, limited to files of that key.
3. Workflow tasks and due notifications: done. `WorkflowTasks` over `TaskQuery`, `DueNotifications` over `DueQuery`.
4. Documentation: done. README with the life-cycle diagram, design, usage, extending, log messages; requirements,
   concepts, ADR-0010, -0012 and -0014 (D30 to D33), `AGENTS.md`.
5. `StoreIndex` retries every document whose contributor failed: done, with the documents of `git-store`.
   `StoreIndexTest.skippedContentComeBackAfterAnEndedRefreshIsRetried` failed before the fix and asserts `isStale()`.

Evidence at the final head `9c59b5c6`: `verify -Ppre-commit` green locally with nothing rewritten; CI green on Java 25
and 27; Sonar 0 open findings, quality gate `OK` with a new-code coverage of 94.6 %.

## Hypotheses

- `git-messaging-inbox/` and `doc/requirements/git-messaging-inbox.adoc` are touched: confirmed.
- `git-store` main and test sources are touched for the new collection kind: confirmed
  (`DocumentCollection.java:73`, `PerKeyCollectionTest`).
- `git-messaging/` is touched only if a task answers a filled link: its sources are not touched, a task carries the
  `TypedLink.DocumentLink`. Its README, usage and extending changed because they called the inbox planned.
- The given spec copy and the ledger copy differed (`spec_differ: true`): the ledger copy adds "Re-grounding at
  `79ad6a6e`" and three surface lines. The ledger copy was used.
- Changed outside the listed surface: `doc/concepts/storage-engine.adoc`, `data-protection.adoc`,
  `directory-and-catalogs.adoc`, ADR-0010, ADR-0012, ADR-0014 and `git-core/doc/design.adoc`.
  `doc/resources/diagrams/module-structure.svg` is deleted: with no module planned it equalled
  `module-dependency-graph.svg`, which `module-structure.adoc` now embeds.

## Findings

- Review before the pull request (one agent): seven findings, fixed in `575aaeb8`. The ones of weight: `expire` and
  `markDone` ignored a stale index, and a broken earlier version blocked the due search after its repair.
- CodeRabbit on `575aaeb8`: eight inline findings. Seven are fixed in `33682a19`, the eighth is documented as a limit
  (see Residue). Its body held four architecture findings, fixed in `33682a19`, and three points without a thread: one
  fixed, two declined with the reason. `review-gate` reported `review_body_findings_total: 0` for this body; the figure
  above is my own count.
- The ones of weight: `erase`, `expire` and `carryOpen` answered `OK` while the store held an inbox back
  (`heldBranches()`), and a write under one key could put a file under another key.
- Sonar listed eight code smells on `575aaeb8` (S1130 five times, S1612, S4449, S6878) and one on `b7013777` (S3776).
  All are fixed.
- Sourcery refused the size (6,300 changed lines against 2,500). It is optional.

## Decisions taken without asking

- `Inbox` is not provided to `ServiceLoader`, since it needs an open writer. The application passes it to
  `Messaging.open`.
- Every write of the inbox uses a new ULID as its draft key and discards the draft unless the save succeeded.
- A message marked done again is `OK` without a write, and the first instant stays.
- `carryOpen` carries open messages into the writer of the new repository and can be repeated: an inbox that has a
  branch there is left as it is. It refuses as a whole while a file cannot be read or an inbox is held.
- A version that cannot be decoded neither ends nor dates the run of versions of a deadline.
- A held inbox is `REFUSED`, as a save onto a held branch is. `find` still shows a held inbox as it was before the
  offending commit; `usage.adoc` names it as a limit.
- `Inbox.open` is `REFUSED` when `refs/heads/inbox` exists.
- The body, the fragment and the filled link of a message are bounded at 65,536 characters each.
- A document saved while the due search runs makes that search `UNAVAILABLE`. No test covers this answer, because
  nothing calls back between the two reads.
- The due window must end before the last fetch, with a margin for running saves and clock differences. The library
  cannot check it; `usage.adoc` tells the application.
- Executor skew continued under the owner's decision of 2026-12-22: executor 0.1.2312, lane 0.1.2316.
- Commits no reviewer saw: `ba8f3c8c`, `33682a19`, `b7013777`, `9c59b5c6`. `33682a19` changes behaviour in `git-store`
  and in the inbox. CodeRabbit reviewed `575aaeb8` only and is marked `review_complete_after_handling`; its free
  review allowance was used up when the fixes were pushed.

## Questions asked

Four design points, as the spec requires, answered on 2026-12-24, each with the recommended option:

- One draft per message, its key naming recipient and ULID (D30).
- Retention and erasure are called by the application with a caller and an attestation (D31).
- A rotation writes one signed root commit per kept branch; done messages are the named exception (D32).
- The due window covers unmet deadlines of the current state, each once; a deadline already past counts from the save
  that set it (D33).

## Residue

- `git-forms`, for a follow-up: `Deadlines.entered` answers `MALFORMED` for a version of the current state it cannot
  read, for the rules `within` and `review-interval`. One such version blocks every search with `dueAtOrBefore` over
  that kind, also after the document was repaired, until the document leaves the state. `git-forms` was outside this
  plan's surface and PLAN-29 was changing it. `DueNotificationsTest.namesABrokenVersionOfTheState` pins the behaviour
  and must change with the fix, as must _Limits_ in `git-messaging-inbox/doc/usage.adoc` and GDR-INBOX-7 in its
  `design.adoc`.
- PLAN-29 has to merge `main`: this plan changed `AGENTS.md`, `pom.xml` and `git-store`.
- Runbook: gate 2 could ask the reviewer agent for answers that say "done" while the store holds a branch back or an
  index is stale. The review of the pull request found these after the gate builds had run.
- Runbook: S1130 (a `throws` clause no longer needed) and S6878 (a record pattern) are missing from the list of rules
  no local build shows.
