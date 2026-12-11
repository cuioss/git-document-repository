envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:07Z

component=doc-requirements
category=bug
source=qgate 6-finalize 15dc2b (code-review, doc/requirements/git-messaging.adoc:35-36)

# A send path must check that each recipient still exists before writing data about them

## What happened

The requirements never checked recipient pseudonyms, so a send could write messages for an erased person. Bot review
comment 0f4759 later found the related race (an in-flight send saving after erasure), and 9dfb88 found that its fix
was worded with the waits in an ambiguous order.

## Rule

Any operation that writes data about a person must state when it checks that the person exists and is not erased,
and how it is ordered against a concurrent erasure.
