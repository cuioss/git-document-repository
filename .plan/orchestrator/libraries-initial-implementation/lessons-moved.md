# Lessons moved to the plan-marshall repository (2026-11-24)

On the operator's word ("move all plan-marshall related stuff in the corresponding inbox"), the 76 lessons of this repository's lessons store whose component
is `plan-marshall:*` or a domain bundle `pm-*` (74 and, in a second step the same day, 2 `pm-dev-java`) were filed as `candidate-lesson` messages into the `lessons-routing` epic of `/home/oliver/git/plan-marshall`
(`.plan/local/worktrees/_orchestrator/.plan/orchestrator/lessons-routing/inbox/`, sender `libraries-initial-implementation`), and then retired here with
`manage-lessons remove --coverage-verdict superseded` (the tombstone names the message). One `finding` message, `libraries-initial-implementation-075.md`, carries the
epic's tooling findings that are no lessons (review-gate and Sonar reads undecidable on merged PRs, landing facts left `unknown`, token and wall figures,
the silent `manage-logging decision`, the stale architecture inventory). The 9 lessons of this repository's own modules stay in this store (8 `git-store`, 1 `git-core`). The messages sit as untracked files in the plan-marshall ledger worktree until that repository lands its ledger.
Lesson ids cited elsewhere in this ledger (`landings/PLAN-NN.md`, `epic.md`) for those components resolve through this table.

| Lesson id (here, retired) | Component | Inbox message |
|---|---|---|
| `2026-11-24-07-001` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-001.md` |
| `2026-11-18-07-001` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-002.md` |
| `2026-11-18-07-002` | `plan-marshall:manage-findings` | `libraries-initial-implementation-003.md` |
| `2026-11-18-07-003` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-004.md` |
| `2026-11-18-07-004` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-005.md` |
| `2026-11-18-07-005` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-006.md` |
| `2026-11-18-07-006` | `plan-marshall:manage-metrics` | `libraries-initial-implementation-007.md` |
| `2026-11-18-07-007` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-008.md` |
| `2026-11-18-13-001` | `plan-marshall:automatic-review` | `libraries-initial-implementation-009.md` |
| `2026-11-18-13-002` | `plan-marshall:workflow-integration-git` | `libraries-initial-implementation-010.md` |
| `2026-11-18-13-003` | `plan-marshall:manage-findings` | `libraries-initial-implementation-011.md` |
| `2026-11-18-13-004` | `plan-marshall:manage-change-ledger` | `libraries-initial-implementation-012.md` |
| `2026-11-18-13-005` | `plan-marshall:automatic-review` | `libraries-initial-implementation-013.md` |
| `2026-11-18-13-006` | `` | `libraries-initial-implementation-014.md` |
| `2026-11-18-13-007` | `plan-marshall:execute-task` | `libraries-initial-implementation-015.md` |
| `2026-11-18-13-008` | `plan-marshall:automatic-review` | `libraries-initial-implementation-016.md` |
| `2026-11-18-13-009` | `plan-marshall:manage-metrics` | `libraries-initial-implementation-017.md` |
| `2026-11-18-18-001` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-018.md` |
| `2026-11-18-18-002` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-019.md` |
| `2026-11-18-18-003` | `plan-marshall:manage-architecture` | `libraries-initial-implementation-020.md` |
| `2026-11-18-18-004` | `plan-marshall:build-server-client` | `libraries-initial-implementation-021.md` |
| `2026-11-19-06-001` | `` | `libraries-initial-implementation-022.md` |
| `2026-11-19-06-002` | `` | `libraries-initial-implementation-023.md` |
| `2026-11-19-06-003` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-024.md` |
| `2026-11-19-06-004` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-025.md` |
| `2026-11-19-06-005` | `plan-marshall:manage-change-ledger` | `libraries-initial-implementation-026.md` |
| `2026-11-19-06-006` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-027.md` |
| `2026-11-19-06-007` | `plan-marshall:execute-task` | `libraries-initial-implementation-028.md` |
| `2026-11-19-06-008` | `plan-marshall:execute-task` | `libraries-initial-implementation-029.md` |
| `2026-11-19-14-001` | `` | `libraries-initial-implementation-030.md` |
| `2026-11-19-14-002` | `plan-marshall:manage-metrics` | `libraries-initial-implementation-031.md` |
| `2026-11-19-14-003` | `plan-marshall:phase-4-plan` | `libraries-initial-implementation-032.md` |
| `2026-11-19-19-002` | `plan-marshall:manage-tasks` | `libraries-initial-implementation-033.md` |
| `2026-11-19-19-003` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-034.md` |
| `2026-11-19-19-004` | `plan-marshall:workflow-integration-git` | `libraries-initial-implementation-035.md` |
| `2026-11-20-07-001` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-036.md` |
| `2026-11-20-07-002` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-037.md` |
| `2026-11-20-07-003` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-038.md` |
| `2026-11-20-07-004` | `plan-marshall:manage-architecture` | `libraries-initial-implementation-039.md` |
| `2026-11-20-07-005` | `plan-marshall:manage-solution-outline` | `libraries-initial-implementation-040.md` |
| `2026-11-20-14-001` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-041.md` |
| `2026-11-20-14-002` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-042.md` |
| `2026-11-20-17-001` | `plan-marshall:manage-references` | `libraries-initial-implementation-043.md` |
| `2026-11-20-18-001` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-044.md` |
| `2026-11-21-12-001` | `plan-marshall:workflow-integration-git` | `libraries-initial-implementation-045.md` |
| `2026-11-21-12-002` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-046.md` |
| `2026-11-22-13-001` | `plan-marshall:tools-script-executor` | `libraries-initial-implementation-047.md` |
| `2026-11-22-13-002` | `plan-marshall:workflow-integration-sonar` | `libraries-initial-implementation-048.md` |
| `2026-11-22-13-004` | `plan-marshall:plan-marshall` | `libraries-initial-implementation-049.md` |
| `2026-11-22-13-005` | `plan-marshall:platform-runtime` | `libraries-initial-implementation-050.md` |
| `2026-11-22-13-006` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-051.md` |
| `2026-11-22-21-002` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-052.md` |
| `2026-11-22-21-003` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-053.md` |
| `2026-11-22-21-004` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-054.md` |
| `2026-11-23-12-001` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-055.md` |
| `2026-11-23-12-002` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-056.md` |
| `2026-11-23-12-003` | `plan-marshall:manage-metrics` | `libraries-initial-implementation-057.md` |
| `2026-11-23-12-004` | `plan-marshall:build-maven` | `libraries-initial-implementation-058.md` |
| `2026-11-23-12-005` | `plan-marshall:manage-execution-manifest` | `libraries-initial-implementation-059.md` |
| `2026-11-23-12-006` | `plan-marshall:platform-runtime` | `libraries-initial-implementation-060.md` |
| `2026-11-23-14-007` | `plan-marshall:manage-findings` | `libraries-initial-implementation-061.md` |
| `2026-11-23-14-008` | `plan-marshall:plan-marshall` | `libraries-initial-implementation-062.md` |
| `2026-11-23-14-009` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-063.md` |
| `2026-11-23-14-010` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-064.md` |
| `2026-11-23-14-011` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-065.md` |
| `2026-11-24-07-003` | `` | `libraries-initial-implementation-066.md` |
| `2026-11-24-07-004` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-067.md` |
| `2026-11-24-07-006` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-068.md` |
| `2026-11-24-07-007` | `plan-marshall:phase-4-plan` | `libraries-initial-implementation-069.md` |
| `2026-11-24-07-008` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-070.md` |
| `2026-11-24-07-009` | `plan-marshall:plan-marshall` | `libraries-initial-implementation-071.md` |
| `2026-11-24-07-010` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-072.md` |
| `2026-11-24-07-011` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-073.md` |
| `2026-11-24-07-012` | `plan-marshall:manage-execution-manifest` | `libraries-initial-implementation-074.md` |
| `2026-11-19-19-001` | `pm-dev-java:junit-core` | `libraries-initial-implementation-076.md` |
| `2026-11-22-13-003` | `pm-dev-java:ext-triage-java` | `libraries-initial-implementation-077.md` |

Moved at the drain of 2026-11-24 (PLAN-13's landing): eight `candidate-lesson` inbox messages of the plan `plan-13-forms-output-workflow-stepup` were never promoted
into this repository's lessons store; they went straight from the inbox into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall`, and the local messages
were archived. The first column names the local inbox message instead of a lesson id.

| Local inbox message (archived) | Component | Inbox message |
|---|---|---|
| `plan-13-forms-output-workflow-stepup-001.md` | `plan-marshall:workflow-integration-sonar` | `libraries-initial-implementation-080.md` |
| `plan-13-forms-output-workflow-stepup-002.md` | `plan-marshall:manage-change-ledger` | `libraries-initial-implementation-081.md` |
| `plan-13-forms-output-workflow-stepup-003.md` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-082.md` |
| `plan-13-forms-output-workflow-stepup-004.md` | `plan-marshall:recipe-code-review` | `libraries-initial-implementation-083.md` |
| `plan-13-forms-output-workflow-stepup-005.md` | `plan-marshall:manage-status` | `libraries-initial-implementation-084.md` |
| `plan-13-forms-output-workflow-stepup-006.md` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-085.md` |
| `plan-13-forms-output-workflow-stepup-007.md` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-086.md` |
| `plan-13-forms-output-workflow-stepup-008.md` | `plan-marshall:phase-2-refine` | `libraries-initial-implementation-087.md` |

Moved at the drain of 2026-11-25 (PLAN-17's landing), the same way: eleven `candidate-lesson` inbox messages of the plan `plan-17-timestamp-rfc3161`.
Message 005 is a recurrence of `-081` (and of `2026-11-18-13-004`, `-012`) and says so in its payload.

| Local inbox message (archived) | Component | Inbox message |
|---|---|---|
| `plan-17-timestamp-rfc3161-001.md` | `pm-dev-java:java-core` | `libraries-initial-implementation-088.md` |
| `plan-17-timestamp-rfc3161-002.md` | `plan-marshall:workflow-integration-sonar` | `libraries-initial-implementation-089.md` |
| `plan-17-timestamp-rfc3161-003.md` | `plan-marshall:automatic-review` | `libraries-initial-implementation-090.md` |
| `plan-17-timestamp-rfc3161-004.md` | `plan-marshall:tools-file-ops` | `libraries-initial-implementation-091.md` |
| `plan-17-timestamp-rfc3161-005.md` | `plan-marshall:manage-change-ledger` | `libraries-initial-implementation-092.md` |
| `plan-17-timestamp-rfc3161-006.md` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-093.md` |
| `plan-17-timestamp-rfc3161-007.md` | `plan-marshall:workflow-integration-git` | `libraries-initial-implementation-094.md` |
| `plan-17-timestamp-rfc3161-008.md` | `plan-marshall:workflow-integration-sonar` | `libraries-initial-implementation-095.md` |
| `plan-17-timestamp-rfc3161-009.md` | `plan-marshall:phase-2-refine` | `libraries-initial-implementation-096.md` |
| `plan-17-timestamp-rfc3161-010.md` | `plan-marshall:build-maven` | `libraries-initial-implementation-097.md` |
| `plan-17-timestamp-rfc3161-011.md` | `plan-marshall:execution-context` | `libraries-initial-implementation-098.md` |

Moved at the drain of 2026-11-25 (PLAN-22's landing), the same way: sixteen of the 23 `candidate-lesson` inbox messages of the plan `plan-22-store-hardening`. Messages
016, 021 and 023 are recurrences of `-090`, `-081`/`-092` and `-098` and say so in their payloads; 017, 019 and 020 name the related earlier message. The other seven were
not moved: six are rules of this repository's own modules and were promoted into the local lessons store (below), and 004 repeats the open item "empty
`skills_by_profile`" and was discarded onto it.

| Local inbox message (archived) | Component | Inbox message |
|---|---|---|
| `plan-22-store-hardening-001.md` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-099.md` |
| `plan-22-store-hardening-002.md` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-100.md` |
| `plan-22-store-hardening-010.md` | `plan-marshall` (the review of a hardening plan) | `libraries-initial-implementation-101.md` |
| `plan-22-store-hardening-011.md` | `plan-marshall:manage-findings` | `libraries-initial-implementation-102.md` |
| `plan-22-store-hardening-012.md` | `plan-marshall:manage-architecture` | `libraries-initial-implementation-103.md` |
| `plan-22-store-hardening-013.md` | `plan-marshall:manage-solution-outline` | `libraries-initial-implementation-104.md` |
| `plan-22-store-hardening-014.md` | `plan-marshall:workflow-integration-git` | `libraries-initial-implementation-105.md` |
| `plan-22-store-hardening-015.md` | `plan-marshall:plan-orchestrator` | `libraries-initial-implementation-106.md` |
| `plan-22-store-hardening-016.md` | `plan-marshall:automatic-review` | `libraries-initial-implementation-107.md` |
| `plan-22-store-hardening-017.md` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-108.md` |
| `plan-22-store-hardening-018.md` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-109.md` |
| `plan-22-store-hardening-019.md` | `plan-marshall:manage-metrics` | `libraries-initial-implementation-110.md` |
| `plan-22-store-hardening-020.md` | `plan-marshall:automatic-review` | `libraries-initial-implementation-111.md` |
| `plan-22-store-hardening-021.md` | `plan-marshall:manage-change-ledger` | `libraries-initial-implementation-112.md` |
| `plan-22-store-hardening-022.md` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-113.md` |
| `plan-22-store-hardening-023.md` | `plan-marshall:persona-plan-marshall-agent` | `libraries-initial-implementation-114.md` |

Kept in this repository (promoted into the local lessons store on 2026-11-25; not moved):

| Local inbox message (archived) | Local lesson | Component |
|---|---|---|
| `plan-22-store-hardening-003.md` | `2026-11-25-08-001` | `git-store` |
| `plan-22-store-hardening-005.md` | `2026-11-25-08-002` | `git-store` |
| `plan-22-store-hardening-006.md` | `2026-11-25-08-003` | `git-store` |
| `plan-22-store-hardening-007.md` | `2026-11-25-08-004` | `git-store` |
| `plan-22-store-hardening-008.md` | `2026-11-25-08-005` | `git-store` |
| `plan-22-store-hardening-009.md` | `2026-11-25-08-006` | `git-core` |
| `plan-22-store-hardening-004.md` | discarded onto the open item "empty `skills_by_profile`" | `git-store` |

Moved at the drain of 2026-11-27 (PLAN-14's landing), the same way: thirteen of the 22 `candidate-lesson` inbox messages of the plan `plan-14-forms-deadlines-links-numbers`
(sender `libraries-initial-implementation`, written from `/home/oliver/git/plan-marshall`; messages `-115` to `-127`). The other nine were not moved: seven are rules of this
repository's own modules and were promoted into the local lessons store (below), and 004 and 005 repeat the open item "empty `skills_by_profile`" (now also `git-forms`
`implementation` and `module_testing`) and were discarded onto it.

| Local inbox message (archived) | Component | Inbox message |
|---|---|---|
| `plan-14-forms-deadlines-links-numbers-001.md` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-115.md` |
| `plan-14-forms-deadlines-links-numbers-002.md` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-116.md` |
| `plan-14-forms-deadlines-links-numbers-012.md` | `plan-marshall:manage-findings` | `libraries-initial-implementation-117.md` |
| `plan-14-forms-deadlines-links-numbers-013.md` | `plan-marshall:manage-solution-outline` | `libraries-initial-implementation-118.md` |
| `plan-14-forms-deadlines-links-numbers-014.md` | `plan-marshall:manage-architecture` | `libraries-initial-implementation-119.md` |
| `plan-14-forms-deadlines-links-numbers-015.md` | `plan-marshall:workflow-integration-git` | `libraries-initial-implementation-120.md` |
| `plan-14-forms-deadlines-links-numbers-016.md` | `plan-marshall:manage-change-ledger` | `libraries-initial-implementation-121.md` |
| `plan-14-forms-deadlines-links-numbers-017.md` | `plan-marshall:phase-6-finalize` | `libraries-initial-implementation-122.md` |
| `plan-14-forms-deadlines-links-numbers-018.md` | `plan-marshall:phase-5-execute` | `libraries-initial-implementation-123.md` |
| `plan-14-forms-deadlines-links-numbers-019.md` | `plan-marshall:platform-runtime` | `libraries-initial-implementation-124.md` |
| `plan-14-forms-deadlines-links-numbers-020.md` | `plan-marshall:execution-context` | `libraries-initial-implementation-125.md` |
| `plan-14-forms-deadlines-links-numbers-021.md` | `plan-marshall:execution-context` | `libraries-initial-implementation-126.md` |
| `plan-14-forms-deadlines-links-numbers-022.md` | `plan-marshall:workflow-integration-sonar` | `libraries-initial-implementation-127.md` |

Kept in this repository (promoted into the local lessons store on 2026-11-27; not moved):

| Local inbox message (archived) | Local lesson | Component |
|---|---|---|
| `plan-14-forms-deadlines-links-numbers-003.md` | `2026-11-27-22-001` | `git-forms` |
| `plan-14-forms-deadlines-links-numbers-006.md` | `2026-11-27-22-002` | `git-forms` |
| `plan-14-forms-deadlines-links-numbers-007.md` | `2026-11-27-22-003` | `git-forms` |
| `plan-14-forms-deadlines-links-numbers-008.md` | `2026-11-27-22-004` | `git-forms` |
| `plan-14-forms-deadlines-links-numbers-009.md` | `2026-11-27-22-005` | `git-forms` |
| `plan-14-forms-deadlines-links-numbers-010.md` | `2026-11-27-22-006` | `git-forms` (and `git-store`) |
| `plan-14-forms-deadlines-links-numbers-011.md` | `2026-11-27-22-007` | `git-forms` |
| `plan-14-forms-deadlines-links-numbers-004.md`, `-005.md` | discarded onto the open item "empty `skills_by_profile`" | `git-forms` |

## Drain of 2026-11-30 (PLAN-26 and PLAN-28): 34 candidate lessons

Filed as `candidate-lesson` messages into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (sender `libraries-initial-implementation`, 14 messages, 128 to 141;
the target epic was `orchestrating` when written). Where two plans reported the same lesson one message carries both sources.

| Local inbox message(s) (archived) | Component | Inbox message |
|---|---|---|
| `plan-26-...-001.md`, `plan-28-...-001.md` | `plan-marshall:build-maven` (executor drift) | `libraries-initial-implementation-128.md` |
| `plan-26-...-002.md` | `plan-marshall:manage-architecture` | `libraries-initial-implementation-129.md` |
| `plan-26-...-003.md`, `plan-28-...-002.md` | `plan-marshall:manage-findings` | `libraries-initial-implementation-130.md` |
| `plan-26-...-004.md`, `plan-28-...-003.md` | `plan-marshall:manage-solution-outline` | `libraries-initial-implementation-131.md` |
| `plan-26-...-005.md`, `plan-28-...-016.md` | `plan-marshall:build-maven` (whole-tree timeout) | `libraries-initial-implementation-132.md` |
| `plan-26-...-014.md` | `plan-marshall:workflow-integration-sonar` | `libraries-initial-implementation-133.md` |
| `plan-26-...-015.md`, `plan-28-...-017.md` | `plan-marshall:phase-6-finalize` (dispatch boundaries) | `libraries-initial-implementation-134.md` |
| `plan-28-...-005.md` | `plan-marshall:phase-3-outline` | `libraries-initial-implementation-135.md` |
| `plan-28-...-008.md` | `plan-marshall:workflow-integration-sonar` | `libraries-initial-implementation-136.md` |
| `plan-28-...-013.md` | `plan-marshall:phase-6-finalize` (ci classification) | `libraries-initial-implementation-137.md` |
| `plan-28-...-014.md` | `plan-marshall:phase-6-finalize` (simplify revert) | `libraries-initial-implementation-138.md` |
| `plan-28-...-015.md` | `plan-marshall:plan-orchestrator` (read-only module versus sweep) | `libraries-initial-implementation-139.md` |
| `plan-28-...-018.md` | `plan-marshall:build-maven` / `manage-change-ledger` | `libraries-initial-implementation-140.md` |
| `plan-28-...-019.md` | `plan-marshall:manage-change-ledger` | `libraries-initial-implementation-141.md` |

Kept in this repository (promoted into the local lessons store on 2026-11-30; not moved):

| Local inbox message (archived) | Local lesson | Component |
|---|---|---|
| `plan-26-...-006.md` | `2026-11-30-16-001` | `git-timestamp` |
| `plan-26-...-007.md` | `2026-11-30-16-002` | `git-timestamp` |
| `plan-26-...-008.md` | `2026-11-30-16-003` | `git-timestamp` |
| `plan-26-...-009.md` | `2026-11-30-16-004` | `git-timestamp` (the cui-rewrite marker placement is a rule of this repository's code) |
| `plan-26-...-010.md` | `2026-11-30-16-005` | `git-timestamp` |
| `plan-26-...-011.md` | `2026-11-30-16-006` | `git-timestamp` |
| `plan-26-...-012.md` | `2026-11-30-16-007` | `git-timestamp` |
| `plan-26-...-013.md` | `2026-11-30-16-008` | `git-timestamp` |
| `plan-28-...-004.md` | `2026-11-30-16-009` | `git-store` (and `git-forms`) |
| `plan-28-...-007.md` | `2026-11-30-16-010` | `git-forms` |
| `plan-28-...-009.md` | `2026-11-30-16-011` | `git-store` (and `git-directory` specification) |
| `plan-28-...-010.md` | `2026-11-30-16-012` | `git-store` |
| `plan-28-...-011.md` | `2026-11-30-16-013` | `git-store` |
| `plan-28-...-012.md` | `2026-11-30-16-014` | `git-store` (and `git-forms`) |
| `plan-28-...-006.md` | discarded onto the open item "empty `skills_by_profile`" (already a Watch; recurrence recorded) | `git-store`, `git-forms`, `git-timestamp` |

## Drain of 2026-11-30 (PLAN-25): 9 candidate lessons

All nine are plan-marshall component lessons; none concerns a module of this repository. Filed as `candidate-lesson` messages into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (sender `libraries-initial-implementation`, 142 to 150; untracked there).

| Local inbox message (archived) | Component | Inbox message |
|---|---|---|
| `plan-25-...-001.md` | `plan-marshall:automatic-review` (leaf wait backgrounded) | `libraries-initial-implementation-142.md` |
| `plan-25-...-002.md` | `plan-marshall:phase-6-finalize` (commit after the gates) | `libraries-initial-implementation-143.md` |
| `plan-25-...-003.md` | `plan-marshall:phase-3-outline` (guard on every reader of an input) | `libraries-initial-implementation-144.md` |
| `plan-25-...-004.md` | `plan-marshall:persona-documenter` (guarantee the code only attempts) | `libraries-initial-implementation-145.md` |
| `plan-25-...-005.md` | `plan-marshall:phase-2-refine` (retry path of a frozen decision) | `libraries-initial-implementation-146.md` |
| `plan-25-...-006.md` | `plan-marshall:manage-solution-outline` (`--number`) | `libraries-initial-implementation-147.md` |
| `plan-25-...-007.md` | `plan-marshall:execution-context` (line-locate without Grep) | `libraries-initial-implementation-148.md` |
| `plan-25-...-008.md` | `plan-marshall:phase-6-finalize` (re-fire after a loop-back) | `libraries-initial-implementation-149.md` |
| `plan-25-...-009.md` | `plan-marshall:phase-3-outline` (per-file assessments, deep lane) | `libraries-initial-implementation-150.md` |

## Drain of 2026-12-01 (PLAN-29): 16 candidate lessons

Eight concern this repository's `git-forms` and are three local lessons (aggregated by cluster; the first also relates to `2026-11-25-08-005`). Eight are plan-marshall component lessons: three new messages filed into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (151 to 153, untracked there) and four recurrences folded into earlier messages of the PLAN-25 drain by `inbox amend` (revision 1: the earlier body kept, a "Recurrence" section added). The next message number is 154.

| Local inbox message (archived) | Disposition | Target |
|---|---|---|
| `plan-29-...-001.md`, `-002.md`, `-003.md`, `-007.md` | promoted, one lesson | local `2026-12-01-09-001` (`git-forms`: a duplicate-check key over repository identities uses the admission policy's parser and normalises only what the policy treats as equal) |
| `plan-29-...-004.md`, `-006.md` | promoted, one lesson | local `2026-12-01-09-002` (`git-forms`: a resume path re-applies the release-time checks, a failed read is never collapsed into absent) |
| `plan-29-...-005.md`, `-008.md` | promoted, one lesson | local `2026-12-01-09-003` (`git-forms`: a test probe asserts the bound it reports was observed and the exact failure type) |
| `plan-29-...-009.md`, `-010.md` | promoted, one message | `libraries-initial-implementation-151.md` (`plan-marshall:manage-architecture`, `plan-marshall:manage-findings`: invented flags and verbs) |
| `plan-29-...-011.md` | folded (recurrence) | `libraries-initial-implementation-147.md` amended (`--number` of `get-deliverable`) |
| `plan-29-...-012.md` | folded (recurrence) | `libraries-initial-implementation-142.md` amended (review-bot wait backgrounded at 180 s) |
| `plan-29-...-013.md` | promoted | `libraries-initial-implementation-152.md` (`plan-marshall:phase-5-execute`: a `no_overlap` baseline drift ends the envelope) |
| `plan-29-...-014.md` | folded (recurrence) | `libraries-initial-implementation-148.md` amended (`Grep` denied: state it up front) |
| `plan-29-...-015.md` | folded (recurrence) | `libraries-initial-implementation-149.md` amended (loop-back re-fires every gate; report the delta scope) |
| `plan-29-...-016.md` | promoted | `libraries-initial-implementation-153.md` (`plan-marshall:plan-marshall`: `--step-id` on `record-dispatch-boundary`) |

## Drain of 2026-12-01 (PLAN-24): 25 candidate lessons

Nine messages concern this repository's `git-core` and `git-testing` and are five local lessons (aggregated by cluster). Fifteen are plan-marshall component lessons: seven new messages filed into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (154 to 160, untracked there) and five recurrences folded into earlier messages by `inbox amend` (142 and 147 and 149 to revision 2, 151 and 153 to revision 1). One message became a Watch. The next message number is 161. The body of local lesson `2026-12-01-09-006` was corrected after the landing analysis: the lane's message says the staged-index defect was fixed, the merged code did not change `commit()` and the limit is recorded as an owner decision.

| Local inbox message (archived) | Disposition | Target |
|---|---|---|
| `plan-24-...-001.md` | promoted | local `2026-12-01-09-004` (`git-core`: the case fold and its Unicode traps) |
| `plan-24-...-009.md` | promoted | local `2026-12-01-09-005` (`git-core`: a specification test for a constant repeated in several documents) |
| `plan-24-...-010.md`, `-014.md` | promoted, one lesson | local `2026-12-01-09-006` (`git-core`: a narrowed rule or a new failure point drops what the old behaviour enforced) |
| `plan-24-...-004.md`, `-011.md` | promoted, one lesson | local `2026-12-01-09-007` (`git-core`: host-dependent tests, the `symbolicLink` helper, the exception family, the CI JDK) |
| `plan-24-...-012.md`, `-015.md`, `-020.md` | promoted, one lesson | local `2026-12-01-09-008` (`git-core`: the copies of a narrowed rule in `general.adoc`, `pm-mcp-core.adoc` and tests) |
| `plan-24-...-005.md` | promoted | `libraries-initial-implementation-154.md` (`plan-marshall:workflow-integration-git`: `git-workflow commit` with nothing staged) |
| `plan-24-...-003.md` | promoted | `libraries-initial-implementation-155.md` (`plan-marshall:phase-6-finalize`: a review-bot fix to an undeclared file) |
| `plan-24-...-013.md` | promoted | `libraries-initial-implementation-156.md` (`plan-marshall:phase-6-finalize`: `weakened_test` on a parameterized test) |
| `plan-24-...-016.md`, `-019.md` | promoted, one message | `libraries-initial-implementation-157.md` (`plan-marshall:phase-3-outline`: one owner per shared file) |
| `plan-24-...-017.md`, `-021.md` | promoted, one message | `libraries-initial-implementation-158.md` (`plan-marshall:phase-3-outline`, `phase-5-execute`: survey population and footprint) |
| `plan-24-...-018.md` | promoted | `libraries-initial-implementation-159.md` (`plan-marshall:phase-3-outline`: the verification command verbatim) |
| `plan-24-...-022.md` | promoted | `libraries-initial-implementation-160.md` (`plan-marshall:phase-6-finalize`: `architecture-refresh` of untouched modules) |
| `plan-24-...-002.md` | folded (recurrence) | `libraries-initial-implementation-149.md` amended, revision 2 |
| `plan-24-...-006.md` | folded (recurrence) | `libraries-initial-implementation-147.md` amended, revision 2 |
| `plan-24-...-007.md`, `-008.md` | folded (recurrence) | `libraries-initial-implementation-151.md` amended, revision 1 |
| `plan-24-...-024.md` | folded (recurrence) | `libraries-initial-implementation-142.md` amended, revision 2 (the measured 180 s ceiling) |
| `plan-24-...-025.md` | folded (recurrence) | `libraries-initial-implementation-153.md` amended, revision 1 |
| `plan-24-...-023.md` | discarded onto a Watch | `epic.md` Watches: `-Ppre-commit` may rewrite files no plan changed |

## Drain of 2026-12-01 (PLAN-15): 10 candidate lessons

Ten candidate lessons of `plan-15-directory-catalogs-persons`; all concern plan-marshall tooling, none a module of this repository. Seven were filed as new messages into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (numbers 161 to 167) and three as recurrences by `inbox amend`. Two local lessons come from the landing analysis itself (`2026-12-01-13-001`, `-002`). The next lessons number is 168.

| Message | Disposition | Where |
|---|---|---|
| `plan-15-...-001.md` | promoted (new) | `libraries-initial-implementation-161.md` (PR-body edit inside the comment barrier window) |
| `plan-15-...-002.md` | promoted (new) | `libraries-initial-implementation-162.md` (loop-back budget keyed by source name) |
| `plan-15-...-003.md` | promoted (new) | `libraries-initial-implementation-163.md` (invented `accumulate-agent-usage` figures) |
| `plan-15-...-004.md` | folded (recurrence) | `libraries-initial-implementation-113.md` amended, revision 1 (squash message) |
| `plan-15-...-005.md` | promoted (new) | `libraries-initial-implementation-164.md` (loop-back ceiling spent early) |
| `plan-15-...-006.md` | promoted (new) | `libraries-initial-implementation-165.md` (blocking fixes outside fix tasks) |
| `plan-15-...-007.md` | folded (recurrence) | `libraries-initial-implementation-149.md` amended, revision 3 (re-fire cost) |
| `plan-15-...-008.md` | promoted (new) and confirms a Watch | `libraries-initial-implementation-166.md`; `epic.md` Watches: `-Ppre-commit` may rewrite files no plan changed |
| `plan-15-...-009.md` | folded (recurrence) | `libraries-initial-implementation-134.md` amended, revision 1 (`[DISPATCH]` lines) |
| `plan-15-...-010.md` | promoted (new) | `libraries-initial-implementation-167.md` (hand-backs counted as operator turns) |
| `plan-15-...-011.md` | landing | reconciled, `landings/PLAN-15.md` |

## Drain of 2026-12-01 (PLAN-27): 19 candidate lessons, one finding of PLAN-16

Nineteen candidate lessons of `plan-27-forms-stages`, one finding of `plan-16-directory-login-lifecycle` and the landing. Standing rule 2: five were filed as new messages into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (numbers 168 to 172), eight as recurrences by `inbox amend` with the original body kept (129, 130, 133, 140, 145, 149, 151 twice, 166); standing rule for this repository's modules: four went into the local lessons store (component `git-forms`); one is folded into an open item of this epic.

| Message | Disposition | Where |
|---|---|---|
| `plan-27-...-001.md` | folded (recurrence) | `libraries-initial-implementation-145.md` amended, revision 1 (a specification states a guarantee the code only attempts: the stage restore) |
| `plan-27-...-002.md` | promoted (local) | `2026-12-01-18-001` (a gate stated as "every X" needs one test per entry path) |
| `plan-27-...-003.md` | promoted (new) | `libraries-initial-implementation-168.md` (fix-round commit messages overclaim) |
| `plan-27-...-004.md` | promoted (new) | `libraries-initial-implementation-169.md` (an outline cites an open question it does not carry) |
| `plan-27-...-005.md` | folded | `epic.md` open item: empty `skills_by_profile` of `git-forms`, `git-store`, `git-timestamp` (the operator accepted both findings in the run) |
| `plan-27-...-006.md` | promoted (new) | `libraries-initial-implementation-170.md` (implementation tasks that own documents trip the test/impl mapping validator) |
| `plan-27-...-007.md` | promoted (local) | `2026-12-01-18-002` (key a protection rule on the stored fact, not a derived status) |
| `plan-27-...-008.md` | promoted (local) | `2026-12-01-18-003` (classify values through the `DataNode` predicate) |
| `plan-27-...-009.md` | promoted (local) | `2026-12-01-18-004` (check every restatement of a rule against the full partition) |
| `plan-27-...-010.md` | folded (recurrence) | `libraries-initial-implementation-129.md` amended, revision 1 (`architecture search` flags) |
| `plan-27-...-011.md` | folded (recurrence) | `libraries-initial-implementation-130.md` amended, revision 1 (`manage-findings` verbs) |
| `plan-27-...-012.md` | folded (recurrence) | `libraries-initial-implementation-151.md` amended, revision 1 (`manage-status read --field`) |
| `plan-27-...-013.md` | promoted (new) | `libraries-initial-implementation-171.md` (the pipeline's own rebase leaves six steps ungated) |
| `plan-27-...-014.md` | promoted (new) | `libraries-initial-implementation-172.md` (the conflict gate forbade the merge queue the ruleset requires) |
| `plan-27-...-015.md` | folded (recurrence) | `libraries-initial-implementation-133.md` amended, revision 1 (Sonar rules first run in CI) |
| `plan-27-...-016.md` | folded (recurrence) and confirms a Watch | `libraries-initial-implementation-166.md` amended, revision 1; `epic.md` Watches: `-Ppre-commit` may rewrite files no plan changed (third plan) |
| `plan-27-...-017.md` | folded (recurrence) | `libraries-initial-implementation-149.md` amended, revision 4 (re-fire cost and the whole-tree gate per task) |
| `plan-27-...-018.md` | folded (recurrence) | `libraries-initial-implementation-151.md` amended, revision 2 (`qgate query`, `inbox detect --source-id`, a multi-path flag) |
| `plan-27-...-019.md` | folded (recurrence) | `libraries-initial-implementation-140.md` amended, revision 1 (no build row in the change-ledger, dispatch rows) |
| `plan-27-...-020.md` | landing | reconciled, `landings/PLAN-27.md` |
| `plan-16-...-001.md` | observed (finding) | `epic.md` Open Defects: `git-store` has no accessor for the bare clone of a `StoreWriter` |

## Drain of 2026-12-02 (PLAN-16): 9 candidate lessons

Nine candidate lessons of `plan-16-directory-login-lifecycle` and the landing. Standing rule 2: two were filed as new messages into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (173 and 174), five as recurrences by `inbox amend` with the original body kept (132, 134, 151, 163, 164); standing rule for this repository's modules: three went into the local lessons store (component `git-directory`). Message 004 holds two lessons and was dispositioned twice (the chain-commit rule new, the build timeout a recurrence).

| Message | Disposition | Where |
|---|---|---|
| `plan-16-...-002.md` | promoted (local) | `2026-12-02-16-001` (a hand-rolled scanner guarding a security or size property is fail-closed from the first round) |
| `plan-16-...-003.md` | promoted (local) | `2026-12-02-16-002` (a refusal added by a fix needs a test of the nearest legitimate input) |
| `plan-16-...-004.md` | promoted (new) and folded (recurrence) | `libraries-initial-implementation-173.md` (state the fix-task chain committed at its tail); `libraries-initial-implementation-132.md` amended, revision 1 (the whole-tree build timeout) |
| `plan-16-...-005.md` | promoted (local) | `2026-12-02-16-003` (fetch and verify an external citation before it enters a specification) |
| `plan-16-...-006.md` | folded (recurrence) | `libraries-initial-implementation-164.md` amended, revision 1 (review and triage budgets, redesign after the third round) |
| `plan-16-...-007.md` | folded (recurrence, a lead) | `libraries-initial-implementation-151.md` amended, revision 3 (7 script failures on three notations, not re-analysed) |
| `plan-16-...-008.md` | folded (recurrence) | `libraries-initial-implementation-163.md` amended, revision 1 (invented usage figures) |
| `plan-16-...-009.md` | promoted (new) | `libraries-initial-implementation-174.md` (a leaf closed a finalize step with `mark-step-done --force`) |
| `plan-16-...-010.md` | folded (recurrence) | `libraries-initial-implementation-134.md` amended, revision 2 (a `[DISPATCH]` line for every finalize step firing, `step_id` on each boundary row) |
| `plan-16-...-011.md` | landing | reconciled, `landings/PLAN-16.md` |

## Drain of 2026-12-04 (PLAN-30): 83 candidate lessons, one finding, the landing

Eighty-three candidate lessons of `plan-30-docs-restructure`, mostly raw Q-Gate records sent unclassified. One read-only level-3 leaf grouped them into 22 clusters (83 read, 83 assigned); the orchestrator adjudicated and filed them. Standing rule 2: 5 new messages into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (175 to 179) and 10 recurrences by `inbox amend`; standing rule for this repository: 5 local lessons. The raw records are in `inbox/archive/plan-30-docs-restructure/`.

| Messages (`plan-30-docs-restructure-`) | Disposition | Where |
|---|---|---|
| 001, 026 | discarded | run-only records, resolved in the run |
| 002, 016 | promoted (new) | 175 (no verb removes a stale `key_packages` entry) |
| 003 to 008 | promoted (new) | 176 (`keyword_drift` ignores referenced outline sections) |
| 009 | folded | `epic.md` open item: empty `skills_by_profile` (documentation module testing and the `git-store`, `git-forms`, `git-timestamp` profiles; current state not re-checked) |
| 010 to 015 | folded (recurrence) | 170 revision 1 (module-mapping validator on a documentation move) |
| 017 to 020 | promoted (local) | `2026-12-04-10-001` (status lists wrong in both directions) |
| 021 to 023, 030, 068 | promoted (local) | `2026-12-04-10-002` (statements contradicting code) |
| 024, 025, 031 to 033, 065, 067, 073 | promoted (local) | `2026-12-04-10-003` (splitting requirements from design) |
| 027 to 029, 038, 043 to 045 | folded (recurrence) | 156 revision 1 (`weakened_test` on moved assertions) |
| 034, 036, 041, 047, 069 | promoted (local) | `2026-12-04-10-004` (a never-loaded bound on every read path) |
| 035, 040, 046, 051, 055, 080 | folded (recurrence) | 155 revision 1 (an accepted change re-raised at every head) |
| 037, 042 | promoted (new) | 177 (review state in the PR-body draft goes stale) |
| 039, 048 to 050, 052 to 054, 056 to 064, 066, 070 to 072 | promoted (local) | `2026-12-04-10-005` (the reference check failing open) |
| 074 | folded (recurrence) | 130 revision 2 (`qgate query`) |
| 075 | folded (recurrence) | 131 revision 1 (`get-deliverable --number`) |
| 076 | promoted (new) | 178 (phase transition refused late for missing ledger rows) |
| 077 | folded (recurrence) | 129 revision 2 (`architecture` flags) |
| 078 | promoted (new) | 179 (`review_completeness` bot flag shapes) |
| 079 | folded (recurrence) | 164 revision 2 (unbounded review of a fail-open check) |
| 081 | folded (recurrence) | 166 revision 2 (resolved gate differs from the documented one) |
| 082 | folded (recurrence) | 140 revision 2 (build time and tokens unmeasured) |
| 083 | folded (recurrence) | 125 revision 1 (leaves without search tools) |
| 084 | landing | reconciled, `landings/PLAN-30.md` |
| 085 | observed (finding) | the landing's correction, used in the report |

# Drain of PLAN-34's lessons (2026-12-06)

The 30 `candidate-lesson` messages of `plan-34-module-docs` (`plan-34-module-docs-001` to `-030`), clustered by a read-only level-3 leaf into 14 clusters; the operator chose the proposal ("1"). Module lessons went to this repository's store as four consolidated lessons (C1 to C4), one cluster was discarded (C5), and the plan-marshall tooling lessons (C6 to C12, 13 messages) were forwarded unchanged as `candidate-lesson` messages into the `lessons-routing` inbox of `/home/oliver/git/plan-marshall` (sender `libraries-initial-implementation`, written from that repository; untracked files in its ledger worktree until it lands). Message 030 (C13, re-run the architecture enrichment) stays queued for the operator's decision on its destination.

| Message | Cluster | Disposition | Where |
|---|---|---|---|
| 001 | C5 | discarded | AGENTS.md and CLAUDE.md already state the rule (cite the source and the JGit version) |
| 003, 010, 011, 015, 016 | C1 | promoted | local lesson `2026-12-06-20-001` (git-store, release-recovery documentation) |
| 002, 005, 006 | C2 | promoted | local lesson `2026-12-06-20-002` (git-directory, privacy guarantees) |
| 004, 007, 008, 012, 013, 014 | C3 | promoted | local lesson `2026-12-06-20-003` (documentation, outcome, retry and cause statements) |
| 009 | C4 | promoted | local lesson `2026-12-06-20-004` (git-store, callback locks) |
| 017 to 029 | C6 to C12 | promoted (forwarded) | `lessons-routing` inbox, `libraries-initial-implementation-180` to `-192` (message n goes to n + 163) |
| 030 | C13 | queued | not dispositioned |
