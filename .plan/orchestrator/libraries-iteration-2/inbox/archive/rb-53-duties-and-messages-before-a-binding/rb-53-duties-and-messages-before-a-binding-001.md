envelope_version=1
sender_type=plan
sender_id=rb-53-duties-and-messages-before-a-binding
epic=libraries-iteration-2
kind=landing
created=2026-12-28T15:59:24Z

```landing-facts
schema=landing-facts/1
plan_id=rb-53-duties-and-messages-before-a-binding
epic=libraries-iteration-2
pr=#285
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

# Landing: PLAN-53 duties and messages before a binding

Pull request #285, merged through the merge queue as `253cdd0e`. Worktree removed, branch pruned locally and on the
remote, `main` pulled. Executor 0.1.2351, lane 0.1.2358 (skew in the last number only, 7).

## Deliverables

1. **Done.** `WorkflowTasks.holders` and `find` ask the directory with `PersonQuery.Binding.BOUND`. Tests
   `WorkflowTasksTest.namesNoEntryWithoutALogin` and `becomesATaskWithTheBinding` failed before the fix (2 of 117, the
   assertions on the holders; main sources then equal to `98a600a9`) and pass after it. The double
   `InboxFixtures.Persons` evaluates the binding of the query.
2. **Done.** `doc/duties.adoc`, listed in `doc/README.adoc`. All 35 rows of the report's duty tables are in the pull
   request body with what became of each. _Signatures at Run Time_ says what the libraries check, when the application
   calls `SignatureVerification.verify` and what binds a finalize to a verified commit, with three named limits.
3. **Done.** Every usage guide (seven) links the page in its setup; the lists of `identity-and-signing.adoc`,
   `data-protection.adoc` and the `git-directory` guide link it; `RefusingFS.systemReader` is a setup step in the
   guides of `git-core` and `git-store`.
4. **Done.** One rule on the attestation (no subject, no session identifier, no other personal data) in GDR-NFR-3, the
   concepts, the Javadoc of `Attestation` and `AGENTS.md`; the caution on binding; `*Fixed:*` lines for DOCS-2, DOCS-3,
   SEC-C-4, SEC-B-5 (documentation part), DIR-A-5; the two answered questions in `doc/quality-report/README.adoc`.

Gates at the merged head `11af2794`: `verify -Ppre-commit` green, 6175 tests, no file rewritten (also at `0e5420df`,
`8af1e512`, `4ac17ec6`); CI green on Java 25 and 27; Sonar 0 open, quality gate OK; review gate `merge_allowed`.

## Hypotheses

- "Every provider of `PersonDirectory` can answer a search for bound entries": **not confirmed.** The contract
  (`PersonDirectory.java:104-106`) lets a provider answer any criterion as `NOT_SUPPORTED`. `WorkflowTasks` passes it
  on (fail closed); Javadoc, `git-messaging-inbox/doc/extending.adoc` and the usage guide say so.

## Findings

- `SignatureVerification.verify` takes a reference, reads it itself and returns no start commit. With `BranchHold`
  able to move a branch back, no application can prove which commit a verification before a finalize covered. The
  page states this as a limit and makes the verification of `Version.reference()` after the finalize the one that
  counts; it detects and does not prevent.
- `Change.reviewed` accepts, for a numbered kind, a tip that moved on with saves of other entries
  (`TransitionGuards.unchangedSince`): such saves lie unverified in the history of the source of a version.
- The example of an attestation in `identity-and-signing.adoc` carried `Login-Time`, against the new rule; replaced.
- A repair of a wrong binding by hand is not checked for unique initials.

## Decisions taken without asking

- Out of the expected surface, on purpose: `doc/duties.adoc` (new), one bullet in `doc/concepts/messaging.adoc`, one
  sentence in `git-core/doc/design.adoc`, Javadoc of `Attestation` (allowed by the spec).
- The 35 report rows: merged, split or corrected as listed in the pull request body; seven rows added.
- Review: CodeRabbit reviewed `0e5420df` and `3d694f07` (8 threads, 3 body findings). Kept with a reason: the
  architecture finding on `NOT_SUPPORTED` (owner's decision), and the sentence of GDR-NFR-3 on what the store cannot
  check (the plan asks for it). One thread was resolved while the reviewer still called it "not addressed": it asks
  for a prevention that needs a change of `git-store`, outside the surface of the plan.
- Commits no full review saw: `11af2794` (documents only); the reviewer verified it in a thread reply.
- `main` moved once during the run (#288, orchestrator ledger only): not merged, as gate 6 allows.
- The review gate parsed the three body findings as `minor-1`, `additional-1`, `additional-2`; own count is the same.
- Sourcery did not review (monthly allowance used up); it is optional.

## Questions asked

1. Deliverable 1: holders are the bound entries only; `PersonEntry.Member` and `Messaging.send` unchanged.
2. Deliverable 4: an attestation holds no subject and no other personal data.

## Residue

- **Follow-up for `git-store` (owner):** a verification by commit id, or a setting that refuses a finalize over an
  unverified commit (the open question of SEC-B-5). Until then the verification before a finalize is no proof.
- SEC-B-2, SEC-B-4, SEC-B-6, SEC-B-8, SEC-B-12, SEC-B-14, SEC-A-9, SEC-A-10 and DOCS-18 stay open in code; the page
  names the duty that follows from each.
- `Trailer.java:46`, `git-directory/README.adoc:88-91`, the attest section of `git-store/doc/usage.adoc` and
  `git-store/doc/design.adoc:1752` state the duty without the full rule (consistent, weaker); left because the plan
  limits `git-store/doc/usage.adoc` to the setup section.
- Runbook: the session restarted once in the middle of a queued gate build; the job id in the progress file was what
  made the wait possible. A gate build waited 14 minutes in the queue behind other sessions.
- The runs of the merge commit `253cdd0e` on `main` are green (Maven Build with the snapshot deploy, Scorecard).
