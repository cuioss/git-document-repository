envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:04Z

component=doc-requirements
category=anti-pattern
source=qgate 6-finalize 2c06cb (code-review, doc/requirements/git-messaging.adoc:15-16)

# Requirements drifted from the ADR they restate: what the size bound counts

## What happened

GDR-MSG-1 counted the document link in the 64 KiB message bound; ADR 0014 D7 does not. Third of three
requirement-versus-ADR mismatches in one document (see 849236, 84bed4).

## Rule

For every bound or limit a requirement states, name what it counts and check that against the decision that sets it.
