envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:45Z

component=doc-requirements
category=bug
source=pr-comment 0f4759 (coderabbit major, PR 148, doc/requirements/git-messaging-inbox.adoc:57, fixed)

# Erasure must be ordered against operations already in flight

## What happened

A send that resolved its recipient before erasure could save its message after both erase operations finished,
leaving a message in an erased person's inbox. Fixed with decision D20 and GDR-INBOX-5: erase in the person directory
first, then call the inbox erase once every running send has returned. The follow-up comment 9dfb88 found the fix
worded so the second wait could be read as following the call.

## Rule

Every erasure design states how it is ordered against writes already running, and the wording puts all waits before
the erase call explicitly.
