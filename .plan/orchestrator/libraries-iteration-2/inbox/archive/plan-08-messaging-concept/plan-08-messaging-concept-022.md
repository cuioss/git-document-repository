envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:49Z

component=doc-writing
category=anti-pattern
source=pr-comment 9dfb88 (coderabbit, PR 148, ADR 0014 line 144, fixed in 16fff99)

# A fix to one document must be worded identically in every document that repeats it

## What happened

The fix for 0f4759 added D20 to the ADR and a paragraph to the concept. Both said the application calls the inbox
erase "once every instance has taken up the erasure. It also waits until every send already running has returned",
which reads as a wait after the call, while GDR-INBOX-5 required both waits before it. The fix introduced a new
contradiction that took another review round.

## Rule

When a review fix adds an ordering or a rule to several documents, write it once, copy the same wording into each,
and put the sequence in reading order (all preconditions, then the action).
