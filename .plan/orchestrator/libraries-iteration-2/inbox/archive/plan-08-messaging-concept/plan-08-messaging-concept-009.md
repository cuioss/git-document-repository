envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:03Z

component=doc-requirements
category=anti-pattern
source=qgate 6-finalize 84bed4 (code-review, doc/requirements/git-messaging.adoc:75-76)

# Requirements drifted from the ADR they restate: drop condition reworded

## What happened

GDR-MSG-6 dropped a delivery "on already used", while ADR 0014 D9 drops it "on requested or reached". The rewording
changed the condition. Second of three requirement-versus-ADR mismatches in one document (see 849236, 2c06cb).

## Rule

When a requirement restates a decision's condition, keep the decision's terms verbatim or check that the paraphrase
selects exactly the same cases.
