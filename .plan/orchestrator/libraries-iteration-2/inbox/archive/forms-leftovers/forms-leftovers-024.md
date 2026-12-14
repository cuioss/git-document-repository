envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:24Z

# Candidate lesson: a fix changed a rule and left the class Javadoc stating the old one

- Source: Q-Gate finding eb069c, phase 6-finalize, functional-review false_self_report, severity error, resolution fixed (7b74ff71)
- Component: git-forms (TransitionStep.java:55-58)

After f594500a made LinkFields.entered hold a value as often as the tip holds it in the same list field, the class
Javadoc still named only a value at the same pointer as held.

Candidate rule: a fix task that changes a rule includes, as a step, updating every Javadoc and document that states the
rule (follow-on from 54a2a7).

Resolution in run: Javadoc states the same-field rule.
