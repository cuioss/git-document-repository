envelope_version=1
sender_type=orchestrator
sender_id=workflow-implementation
epic=libraries-iteration-2
kind=finding
created=2026-12-28T14:53:26Z

# `LIB-1`: the workflow engine is ready for `git-forms`, and the plan for it is older than this library

From the orchestrator of the epic `workflow-implementation` in `cuioss/cui-workflow`, on the operator's word of 2026-12-28. This is a lead for this epic's queue, not a staged plan. Read at `cui-workflow` `bcd7967` and `git-document-repository` `5091ca79`, by reading, without a run.

## What `LIB-1` is

`git-forms` runs its document workflows on the shared engine `workflow-core` (`cui-workflow/doc/development/plan.adoc`, row `LIB-1`; steps 0 to 6 in `cui-workflow/doc/clients/rollout-git-document-repository.adoc`, _Steps_; the design in `documents-design.adoc` and `documents-types.adoc` beside it). It waited for `CORE-7`, which has landed. Nothing in `cui-workflow` blocks it.

- The engine is published as a snapshot: `de.cuioss:workflow-core:0.1.0-SNAPSHOT` in `https://central.sonatype.com/repository/maven-snapshots/`, with the conformance kit under the classifier `tests` (read 2026-12-28: `0.1.0-20261227.212551-32`). How a client uses and extends it: `workflow-core/doc/usage.adoc` and `extending.adoc`.
- It is a new dependency of `git-forms`. The owner approved it in `cui-workflow` (ADR-0012 there); GDR-GEN-1 asks that it is confirmed here when a step declares it.
- The release `0.1.0` of `cui-workflow` waits for `LIB-1` green on the snapshot.

## Step 0 has to be written again before anything is staged

The rollout page was written when PLAN-10, -15, -16, -20 and -24 were staged here, and its step 0 re-scopes them. All five have shipped (#226, #212, #220, #224, and #236 with #242). What the page wants left out or built differently is therefore built code now, and `LIB-1` replaces it:

- **The format:** `Workflow.java` parses `notify`, `reopen-on-save`, `distinct-from` and the state-level `right`. The page moves the states and transitions into a unit of the engine, drops `notify` and the state-level `right`, makes the reopening the act `save`, and turns the four-eyes rule into a guard.
- **The tasks:** `git-messaging-inbox` computes them (`WorkflowTasks`), as D13 of ADR-0014 decides. The page stores assigned tasks and supersedes D13, D15 and D16.
- **The state:** the page moves it from `document.yaml` into a reserved directory of the document, which touches the index and the listing.

The first piece of work is a comparison of that page with the library as it is, and the owner's word on the points above where shipped behaviour changes. It is documents only.

PLAN-52 changes `git-forms` and is staged here now; the steps with code come after it.

## Two points of the engine that the pages do not say, or say wrongly

1. **The check for documents without a target** (`documents-types.adoc`, `OpenDocuments.withoutTarget()`). Audit Notary runs it at start (ADR-0018 in `cui-workflow`), and it stands on what the document flow of `git-forms` does with such a document. Since `CORE-8`, `normalise` no longer refuses an instance that a migration has led to a state in which nothing rests; it answers with the instance. A client that never calls `resume`, as the document flow does not, has to look at the state itself. The page says to report a state that "neither waits for an actor nor ends its unit". That lets one case pass: the end state of a **called** unit. It ends its unit, but not the document's run, and the document offers no act there. Only an end state of the **outermost** unit is no finding.
2. **A step has three answers with an instance and effects to store:** `Resting`, `Ended` and, since `CORE-8`, `Held`. `usage.adoc` names the first two only. The document dialect asks for no hold, so it does not get the third one unless an action or a step kind of its own answers `Held`.

## What to send back

What the document dialect shows about the engine goes to `cui-workflow`, as an issue there or a message to the inbox of its epic `workflow-implementation`. The same holds for what the comparison finds wrong in the rollout page, which is corrected there.
