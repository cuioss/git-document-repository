envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:39Z

component=doc-concepts
category=bug
source=pr-comment 86192c (coderabbit, PR 148, ADR 0014 line 117, fixed)

# Do not claim exactly-once behaviour for a send followed by a separate save

## What happened

ADR 0014 D14 and the concept said the kept notification window "prevents a second send". That holds only when the
send and the save of the window end both succeed; a run stopping between them sends the window again. Fixed: the
concept and new decision D18 state at-least-once delivery and that an application that must not repeat a
notification keeps its own record.

## Rule

When a design pairs an external side effect with a later state save, state the delivery guarantee (at least once or
at most once) and what the caller does about the gap. Never write "nothing is sent twice" without that analysis.
