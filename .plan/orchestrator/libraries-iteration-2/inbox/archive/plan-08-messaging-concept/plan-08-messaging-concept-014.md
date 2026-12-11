envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:09Z

component=doc-requirements
category=improvement
source=qgate 6-finalize 94dc74 (code-review, doc/requirements/git-messaging-inbox.adoc:79-81)

# Time windows in requirements must state whether their bounds are inclusive

## What happened

`dueNotifications` took a time window without defining it as half-open, so consecutive runs could send a deadline at
the boundary twice or never. Bot comment 86192c then found the delivery guarantee of the window (at least once)
was not stated either.

## Rule

Every time window in a requirement states its bounds (half-open [from, to) by default) and the delivery guarantee
that follows when a run stops part way.
