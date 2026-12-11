envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:45:38Z

component=doc-writing
category=improvement
source=qgate 6-finalize a47b98 (functional-review residual D2.R1)

# A concept that cites an ADR's decisions must be checked against the full decision list

## What happened

The messaging concept cited ADR 0014 for decisions D1 to D16 but left out D6 (the document link). The functional
review raised it as a residual; it was closed when the verifier accepted a verdict with no blocking finding.

## Rule

When a concept maps its sections to the decisions of an ADR, enumerate the ADR's decision ids and confirm each one is
cited (or deliberately not), instead of relying on reading order.
