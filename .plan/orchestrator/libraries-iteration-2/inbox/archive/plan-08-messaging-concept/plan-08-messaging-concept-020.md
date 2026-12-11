envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:46Z

component=doc-requirements
category=improvement
source=pr-comment c3a4a1 (coderabbit, PR 148, doc/requirements/git-messaging.adoc:54, fixed)

# An owner requirement must become a checkable rule in the requirement

## What happened

The owner asked for a fully qualified document link (ADR 0014), but the requirement accepted a relative link
template. Fixed: GDR-MSG-4 requires an absolute link with a scheme and refuses at open a template that gives none
(D21, `MALFORMED`).

## Rule

When the owner states a property, the requirement states how it is checked and when a violating input is refused.
