envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:41Z

component=doc-concepts
category=improvement
source=pr-comment 541e95 (coderabbit, PR 148, doc/concepts/messaging.adoc:69, fixed)

# A many-to-one mapping must define what happens when two sources meet one target

## What happened

The type-to-channel mapping allowed two communication types (EMAIL and teams) to use one channel, while the send rule
allowed one delivery per channel. No decision said which address wins. Fixed by recording an open question rather
than inventing a rule.

## Rule

When a configuration maps several keys onto one target, the design states the outcome for a request that hits the
same target through two keys, or records it as an open question.
