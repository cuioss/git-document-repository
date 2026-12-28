# Landing analysis: PLAN-53, one page names every duty, and a request goes to nobody who has not logged in

epic: libraries-iteration-2
workstream: WS-08
pr: #285

- Pull request: #285, merged through the merge queue as `253cdd0e` on 2026-12-28 15:39 UTC (head `11af2794`, 29 files, +758 / −45, one PR).
- Run: `/land-spec`, runbook lane `rb-53-duties-and-messages-before-a-binding`, Fable 5.2, effort not named, plugin 0.1.2351. Landing message
  `rb-53-duties-and-messages-before-a-binding-001` (landing-check: complete except `total_tokens`, sent as `unknown`).
- Re-read after the merge: the runs of the merge commit pass (Maven Build, Scorecard). `review-gate` reads 0 open threads and 3 body findings, none
  as handled, the known reading after a merge; the progress file holds the 3 dispositions. The lane's Sonar `0` is not re-verified.
- Plan profile: `consolidating`.

## Deliverable Fidelity vs Spec

| # | Deliverable | Verdict | Evidence |
|---|---|---|---|
| 1 | The holders of a role are persons who have logged in (SEC-C-4) | shipped-as-specified, by the owner's answer (bound entries only) | `WorkflowTasks.java:191-192`, one query for `holders` and `find`; `WorkflowTasksTest#namesNoEntryWithoutALogin`, `#becomesATaskWithTheBinding` |
| 2 | One page of duties (DOCS-2, SEC-B-5) | shipped, with one false claim (M1) | `doc/duties.adoc` |
| 3 | Every guide leads to the page (DOCS-2) | shipped for seven of eight guides (m4) | the setup of each `usage.adoc` |
| 4 | One rule on the subject in an attestation, the caution on binding (DOCS-3, SEC-C-4, DIR-A-5) | shipped-as-specified, by the owner's answer (no subject, no personal data) | GDR-NFR-3, `Attestation.java`, the concepts and guides |

Outside the expected surface: `doc/duties.adoc` (the new page), one bullet of `doc/concepts/messaging.adoc`, one sentence of `git-core/doc/design.adoc`. The run named all
three; the Javadoc of `Attestation` was allowed by the spec.

## Three-Layer Analysis

Read by one leaf (level-3, read-only) on the merge commit; the orchestrator read the Java diff and the page itself and re-read M1, m1 to m4 and
the infos on `duties.adoc:105` and on the Javadoc of `git-core` at their places. Nothing was run. Verdict: **no blocker, one major (layer 3)**;
layer 1 and layer 2 carry minors only.

### Layer 1 — Specified

- The hypothesis that every provider can answer a search for bound entries does not hold: the contract lets a provider answer any criterion as
  `NOT_SUPPORTED`. The code passes it on, and the documents say so.
- m3 The premise "a task of the person with the first search after the binding" is too absolute, see below.

### Layer 2 — Implemented

- The double of the person directory evaluates the binding of the query (`InboxFixtures.java:223-229`), so both tests can fail. That they failed before
  the fix is the run's report, not shown by reading.
- m4 The guide of `git-testing` has no link.

### Layer 3 — Correct

- **M1** `doc/duties.adoc:167-168`: "a branch that moved since is then `CONFLICT`" for a finalize with `expectedCommitId`. When `main` holds the merge of an earlier
  finalize A whose version is missing, the pinned call completes the version of A and returns `OK`; the pin is not compared and the verified
  commit is not finalized (`DocumentFinalization.java:280-281`, `:408-418`; described in `git-store/doc/usage.adoc:463-469`). An application that follows the page takes `OK` for the
  finalize of its verified commit. The page asks for a verification of the version afterwards, which limits the harm and does not correct the sentence.

## Minors

- m1 `doc/duties.adoc:185`: `Version.reference()` is a tag the clone holds as the remote holds it; a moved tag is walked instead, and the page does not ask for a comparison
  with `Version.commitId()`.
- m2 `doc/duties.adoc:391`: the row on another person's entry leaves out the name and the memberships (`git-directory/doc/usage.adoc:1042-1044`).
- m3 `doc/requirements/git-messaging-inbox.adoc:95` and `WorkflowTasks.java:93`: a binding writes the memberships its user entered, so the person may not hold the role
  afterwards. The usage guide says so.
- m4 `git-testing/doc/usage.adoc`: no link, while `doc/quality-report/documentation.adoc:344` says every guide has one. The module is a test dependency and carries no duty. Record only.
- Infos: `duties.adoc:105` links a section that holds the copy of the proofs and not the separation of the anchor key; the Javadoc of `git-core`
  (`JGitRepositoryOperations.java:104`, `:117`, `RepositoryOperations.java:37`) still says "the recommended setup". Record only.

## Metrics and Anomalies

- `total_tokens`: unknown. Steps: all done; self-review clear. Two questions asked, each answered with the recommended option.
- CodeRabbit reviewed `0e5420df` and `3d694f07` (8 threads, 3 body findings). `11af2794` (documents only) had no full review. Sourcery did not review.
- One gate build waited 14 minutes in the queue behind other sessions.

## Routing and Merge Behavior

- One pull request through the merge queue, before PLAN-51 and PLAN-52, which both have to take `main` in. PLAN-51 also changes `doc/duties.adoc`, a page its spec
  could not name, since PLAN-53 created it. No collision.
- `cleanup_owed=false`; the worktree and the branch are gone.

## Reconciliation Actions

- Row PLAN-53: `shipped`, `pr` = `#285`, `landing` = `landings/PLAN-53.md`; message archived; row and spec archived.

## Follow-Ups

- M1 with m1, m2 and the requirement of m3: deliverable 5 of PLAN-54 (staged, documents only).
- For the owner, no plan: a verification of signatures by commit id, or a setting that refuses a finalize over an unverified commit (the open question of
  SEC-B-5). Until then a verification before a finalize is no proof.
