envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:45:40Z

component=doc-writing
category=improvement
source=qgate 6-finalize 95af94 (functional-review residual D4.R1)

# Adding a planned module to an index must state its dependency edges

## What happened

`doc/README.adoc` named both planned modules (git-messaging, git-messaging-inbox) but stated neither proposed edge
(git-messaging to git-store; git-messaging-inbox to git-messaging and git-forms). The functional review raised it;
it was closed when the verifier accepted a verdict with no blocking finding.

## Rule

When a planned module is added to a module index or table, give its "depends on" edges in the same place, because the
module-layering rule and the module structure concept are read from them.
