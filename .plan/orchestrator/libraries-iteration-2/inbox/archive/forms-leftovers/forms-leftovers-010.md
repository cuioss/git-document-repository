envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:38Z

# Candidate lesson: a fix falsified a public Javadoc the deliverable did not list

- Source: Q-Gate finding a04a37, phase 4-plan, scope_criterion_validator under_coverage, resolution taken_into_account
- Component: git-forms (deliverable 4)

The fix that makes TransitionContext compare the Source-Commit trailer made the public class Javadoc of
DocumentTransitions (lines 90-95) false: it said a numbered entry's version commit does not name the saved commit and
that a byte-identical cycle still reads as finalized. Deliverable 4 updated the limit text only in TransitionContext,
design.adoc and usage.adoc.

Candidate rule: when a fix removes a documented limit, content-search for every statement of that limit (public
Javadoc included) and update all of them, keeping the fallback documented.

Resolution in run: DocumentTransitions Javadoc added to TASK-7.
