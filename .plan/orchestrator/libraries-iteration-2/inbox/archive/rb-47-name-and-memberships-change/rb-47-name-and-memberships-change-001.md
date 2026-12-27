envelope_version=1
sender_type=plan
sender_id=rb-47-name-and-memberships-change
epic=libraries-iteration-2
kind=landing
created=2026-12-27T15:18:16Z

```landing-facts
schema=landing-facts/1
plan_id=rb-47-name-and-memberships-change
epic=libraries-iteration-2
pr=#275
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2351
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# Landing PLAN-47: the name and the memberships of a bound entry can change

Merged as #275, merge commit `342a1c10`, head `6328c489`. Worktree removed, branch pruned, `main` pulled.

## Deliverables

1. **The write** (done). `GitPersonDirectory.saveNameAndMemberships(author, attestation, pseudonym, name, memberships)`
   and its overload with `tags`: one commit on `main`, every other key kept, the checks of a first login plus at least
   one membership, before the save and on the tip of every attempt. Tests: `NameAndMembershipsWriteTest` (14 tests),
   `ErasedAuthorTest` (two new cases).
2. **What follows from a changed membership** (done). Tested in `git-directory`: holders of the old and the new role on
   the writing and the fetching instance, resolution, erasure with the new memberships. No other module changed.
3. **PLAN-44 leftovers** (done). `SubjectHashText.opensBlockText` copies nothing (`SubjectHashTextTest`, allocation
   test seen to fail with the earlier code); `CatalogEntryTagsTest` plants distinct texts; the design says initials of
   an unreadable entry count as free; the `*Fixed:*` line of DIR-A-1 says what is left.
4. **Documents** (done). GDR-DIR-2, 5, 7 with design; usage section _Change the name and the memberships_ (the anchor
   `_a_confirmation_cannot_change_a_team` is gone, its three links follow); concept _Staying Current_; the diagram
   (rendered light and dark, inspected); README, `AGENTS.md`, Javadoc, ADR 0013, `LogMessages.adoc`, quality report;
   the 4,096-character pattern limit for an application catalog entry (PLAN-35 m6).

Evidence: `verify -Ppre-commit` green at `6328c489`, 6054 tests, no file rewritten (also at `e2c76168`, 6053 tests).
CI green on Java 25 and 27; merge-queue run 52126730526 green. Sonar at `6328c489`: 0 open, quality gate OK, coverage
of new code 97.3 %, duplication 0.0 %.

## Hypotheses

- Confirmed by reading: `git-messaging-inbox/.../WorkflowTasks.java:173` asks `persons.find` on every call;
  `git-forms/.../TransitionStep.java:734` asks `persons.entry` per call; `TransitionGuards` compares pseudonyms. So
  tasks, recipients and documents follow the commit without a change there.
- Corrected: "deliverable 2 shows it by tests" holds for search, resolution and erasure only. Tasks of a role and
  recipients of a request to finalize are shown by reading, since a test in `git-messaging-inbox` is outside the
  surface.
- Corrected: a blank membership cannot be passed. The record `Membership` throws `IllegalArgumentException` for a blank
  team or role, so `membership: a blank team or role` is reached only by a value a file cannot hold (an unpaired
  surrogate). The test shows both.

## Findings

- The fresh reviewer (gate 2) found no defect in the write. Fixed from its report: the shared head of the write as one
  method (`onBoundEntry`, against Sonar duplication), a test for the date read on the tip (seen to fail without the
  line), a test for the person's write of unchanged values on a later day, two imprecise document sentences.
- Sonar, first analysis: one finding, `java:S5961` (more than 25 assertions in one test). Fixed by splitting the test.
- CodeRabbit: one thread and three body findings (the gate parsed all three), all on documents, all fixed in
  `6328c489` and confirmed by its answer. Its architecture finding (a self-set membership enters the same roster as an
  administrator's) is answered with a warning in the usage guide and the concept; no code change.
- Sourcery did not review: its monthly allowance is used up (optional reviewer).

## Decisions taken without asking

- Name `saveNameAndMemberships`; result `DirectoryResult<LocalDate>`, the date of the last confirmation the entry holds
  on the tip the save was made on (no public read exposes `confirmed`).
- At least one membership is required, as for a prefilled entry, although `create` accepts none.
- An administrator who changes the own entry counts as the person: the write confirms.
- The person's write of the held values on a later day is a commit that confirms.
- The Sonar finding was fixed without a question to the operator: it lay in a test this plan added, and the fix is a
  split of that test. Nothing was dismissed.
- The body of finding DIR-A-8 in the quality report keeps its dated description ("change by no write"); its `*Fixed:*`
  line names #275. It is the one place a text search still finds the old rule.
- ADR 0013: the bullet on a bound person's tags was reworded in place instead of an amendment note.
- `main` moved once (`.claude/skills/land-spec/SKILL.md`, #274) and was merged before gate 1.
- CodeRabbit reviewed `e2c76168`; `6328c489` (documents and the split test) it saw through its answer to the reply, not
  through a second review (`review_complete_after_handling`).

## Questions asked

- Four through the question tool before the implementation: tags optional (overload); `confirmed` set by the person's
  write only; concurrency as `saveTags`; initials stay when the name changes.
- Executor skew 13 at setup (executor 0.1.2338, lane 0.1.2351): stopped, the user said to continue; at landing both
  read 0.1.2351.

## Residue

- No test in `git-messaging-inbox` or `git-forms` changes a membership and reads tasks, recipients or a document
  afterwards. A follow-up with the owner's word for those modules could add one.
- `DirectorySecretsTest` (the write paths that name no secret) does not list the new write; `NameAndMembershipsWriteTest`
  checks the disclosure for it.
- `LogMessages.adoc`, row `GIT_DIRECTORY-3`, names operations by example now; the row links GDR-DIR-3 and 5 to 7 only
  (DIR-A-16 reports the older gap).
- Runbook: the session's own compaction lost the detail of the spec's sentence on Sonar findings; the summary carried
  "only on the operator's selection", the runbook says "fix every finding". The two should say the same.
