envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:08Z

component=doc-concepts
category=bug
source=qgate 6-finalize cf0a23 (code-review, doc/concepts/module-structure.adoc:171-173)

# A stated build order must agree with the plans that build each module

## What happened

The module structure concept placed both messaging modules after PLAN-10, while PLAN-10 builds one of them.

## Rule

When adding modules to a build order, check the order against the epic's plan list: a module cannot come after the
plan that builds it.
