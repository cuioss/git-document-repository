envelope_version=1
sender_type=plan
sender_id=plan-23-signers-scoped-by-path
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-15T12:31:51Z

# Candidate lesson: shared-state features need a multi-actor race matrix before review

**Cluster:** concurrency and consistency defects in a feature that adds per-writer state over a shared clone (BranchHold in git-store). The review bot found them; the in-plan gates did not.

**Recurring defect:** The plan added a hold that moves shared clone branches and caches per-writer check state. Three in-plan functional-review rounds and two code-review rounds passed, but CodeRabbit then found a series of actor and race scenarios that nobody had modelled. Each one triggered another loop-back (TASK-15..18, then two more correction commits). The scenarios:

- Another writer on the same clone moves the ref, so the cached "checked tip" is stale (`61b36b`, CloneSchedules.java:134; fixed TASK-15).
- Opening a second writer rolls back a shared branch, and the moves are not published to existing observers (`fa471d`, CloneOpening.java:170; fixed TASK-16).
- An open fails part way, and the moves it already made are not handed over (`6d1b81`, CloneOpening.java:175; fixed 0cded32b).
- An observer throws during publication, so later writers are never invalidated (`876f76`, CloneOpening.java:232; fixed 0cded32b), followed by a reentrant invalidation during refresh (`684f0f`; fixed fab6b469).
- The signer policy changes between fetch and publication (`674ada`, DocumentFinalization.java:442; fixed TASK-15).
- An accepted push leaves a stale fetched reference, and a reopen rolls main back (`e55c2a`, DocumentFinalization.java:470; fixed TASK-17). The follow-up fix then mistook a remote rewind or deletion for an unwritten push (`2f231b`, accepted as a known limit).
- A duplicate path in a tree makes the restoration check disagree with the readers (`c4c2ad`, BranchHold.java:799; fixed TASK-15).
- Delayed listener delivery ignores a hold applied later or by another writer (`d521b3` outside-diff item, TASK-18; `aa7571`, accepted as a known limit).
- In-plan, the functional review also found that the writer's own push was not path-checked (`da6b1b`, fixed TASK-8).

**Proposed corrective rule:** When a deliverable adds state that guards a shared resource (refs, a cache, a hold, a lease), the outline must carry an actor/race table before Q-Gate. The table covers:

- the other writers on the same resource;
- a policy or config change mid-operation;
- a failure part way through a multi-step mutation;
- an observer or callback that throws;
- a reentrant call;
- a remote rewind or deletion versus an unwritten local success;
- an ambiguous input (for example duplicate entries).

Each row is either covered by a named test or recorded as an accepted known limit. Functional review checks the table, not only the success criteria.

**Classification:** left to the orchestrator.
