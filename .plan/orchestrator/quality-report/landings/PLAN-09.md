# Landing analysis: PLAN-09, messaging and inbox

epic: quality-report
workstream: WS-04
pr: #316

- Pull request: #316, merged through the merge queue as `7dded25e` on 2027-01-02 06:30 UTC (head `1fa7840a`, 43 files, +827 / −158).
- Run: `/land-spec`, runbook lane `rb-09-messaging-and-inbox`, Opus 5.6, effort not named, plugin 0.1.2369. Landing message complete except `total_tokens`, sent as `unknown`.
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard). `review-gate` reads 0 open threads and 0 body findings, as the lane reports. The lane's Sonar `0` and new coverage of 98.3 % are not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | What messaging and the inbox refuse | shipped, wider than the spec: a file is a message, unreadable or foreign, and `Inbox.deliver` refuses what its searches would not return | `MessageFile.read`, `LinkTemplate.refusal`, `Delivery.linkRefusal`, `MessagingConfiguration.from`; `InboxQueryTest`, `MessageFileTest`, `LinkTemplateTest`, `MessagingConfigurationTest` |
| 2 | Missing tests | shipped-as-specified | the seven tests of MSG-17, `DueNotifications.find(query, view)` |
| 3 | Documents and Javadoc | shipped with two gaps (M2, M3) | ADR-0014, concept, requirements, designs, guides |

Of the 17 findings, 14 are fixed. MSG-7, MSG-11 and MSG-15 have a rest (M1 to M3). The lane reported all 17 as fixed; that is its one misstatement.

## Three-Layer Analysis

Read by one read-only leaf of its own, because reading merged code is the depth the dispatch rule names. The orchestrator
re-read M1, M2, M3 and m1 at their lines. Nothing was built or run. Verdict: no blocker; layer 1 clean, layer 2 one finding,
layer 3 findings in documents only.

### Layer 1 — Specified

- The hypothesis holds: `MessageBody.refusal()` refuses no body an earlier send has written, since `send` asks it before any delivery.

### Layer 2 — Implemented

- **M1, major.** The bound of a file that is read has no test. `MessageFileTest.java:148` decodes a body of 65,537 characters, which `MessageBody.refusal()` refuses by itself. `isWithinBound` can go from `MessageFile.java:127` and no test fails.

### Layer 3 — Correct

- **M2, major (false statement).** `git-messaging-inbox/doc/usage.adoc:220`: "nobody holds the role". The list is also empty when only entries without a login hold it (`PersonQuery.Binding.BOUND`), and for a state that names no role.
- **M3, major (false statement).** ADR-0014 D28 (`:179`) and the Javadoc of `Dispatch` (`:43-45`) say that a dropped delivery has a channel that serves the recipient. The delivery on that channel can have failed.

## Minors

- m1 "No message" has two meanings: `git-messaging-inbox/doc/design.adoc:194` and `:255`, `doc/module-reference.adoc:615`, the text of `GIT_MESSAGING_INBOX-103`.
- m2 `git-messaging/doc/extending.adoc:80` states a rule of mail headers without a source.
- m3 The `LinkageError` arm of `Messaging.loadChannels` is reached by its test on Java 25 only. Not shown by reading.

## Metrics and Anomalies

- `total_tokens`: unknown. CodeRabbit reviewed `48ccc6d1`; the fixes of its review and two merges of `main` had no review.

## Routing and Merge Behavior

- One pull request through the merge queue, held for #317 at the request of that session. `cleanup_owed=false`; the worktree and the branch are gone. No collision.

## Reconciliation Actions

- Row PLAN-09: `shipped`, `pr` = `#316`, `landing` = `landings/PLAN-09.md`; message archived; row and spec archived.
- M1 to M3, with m1, m2 and the rest of MSG-5, are deliverable 5 of PLAN-08.
- The report carries the marks of the 17 findings, and those of FORMS-A-5, FORMS-C-16 and MSG-5, closed by #317 and #315.

## Follow-Ups

- Attachments of messages are wanted (owner, 2027-01-02) and have no plan: how a body names them and what a channel receives is open (`doc/concepts/messaging.adoc`, _Open Questions_). Watch in `epic.md`.
- `doc/concepts/module-structure.adoc` names plan numbers. PLAN-10 takes it.
