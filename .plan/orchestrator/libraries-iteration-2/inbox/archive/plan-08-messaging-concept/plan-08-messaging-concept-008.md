envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:01Z

component=doc-requirements
category=anti-pattern
source=qgate 6-finalize 849236 (code-review, doc/requirements/git-messaging.adoc:69-73)

# Requirements drifted from the ADR they restate: INTERNAL not exempt from contact lookup

## What happened

GDR-MSG-6 did not exempt the INTERNAL type from the contact lookup, so by the requirement's own wording INTERNAL fell
back to EMAIL. ADR 0014 did not intend that. This is one of three requirement-versus-ADR mismatches the code review
found in the same document (see also 84bed4 and 2c06cb).

## Rule

After writing requirements that restate an ADR's decisions, check each requirement against the decision it derives
from, decision by decision, including the special cases (exempt types, exceptions) the decision names.
