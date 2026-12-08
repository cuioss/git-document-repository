envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T10:02:50Z

component=plan-marshall:phase-3-outline
category=improvement
source=retrospective
source_plan=plan-30-docs-restructure
source_phase=6-finalize
spans_records=f71b0a,34684b,adb8ed,60f62d,9d7fe0,703bae,5c8bf5,9dfd3d,05fd1b,c2aa66,6579b3,3c652f,4de2e8,56f234,7ae233,bc7431,f91af5,e4d759,5adffe,6216e2,eec5f2,1e96b6,bdc489

# A hand-written markup parser under the fail-open rubric made code review unbounded

## Observation

Deliverable 9 added `DocumentationReferencesTest`, a line-by-line heuristic reader of AsciiDoc and Markdown, copied into six modules. Code review grades any path on which a broken reference passes as fail-open, so every syntax form the heuristic does not handle is a blocking finding. 15 of the 47 Q-Gate findings of 6-finalize and all 8 CodeRabbit inline comments target this one class. Code review fired 10 times (8 loop-backs, 3 extra rounds granted by the operator) and closed only by operator override with 8 findings accepted, none triggered by a document of the repository. 6-finalize carried 73% of the plan's 13.5M tokens.

## Proposal

At the outline, a check that parses a rich markup language should declare the supported syntax subset as its contract (the forms the repository's documents actually use) and say what happens outside it, so review grades against that contract. Alternatively the code-review rubric could grade a fail-open path whose trigger occurs in no document of the corpus below the blocking line, or the outline could prefer an existing parser (Asciidoctor) over a heuristic when a dependency is approvable.

## Why this is not a duplicate

Those of the 23 records listed above that reached the inbox did so one per finding. This message names the shared cause: the scope of the check was open-ended against a rubric that blocks on every unhandled form.
