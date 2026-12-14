envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:31Z

# Candidate lesson: "held" must be scoped to fields of the same kind

- Source: Q-Gate finding d358f1, phase 6-finalize, code-review, severity error, resolution fixed (TASK-016, 9aab52b6)
- Component: git-forms (LinkFields.java:94-115)

The person check treated a value the tip holds in a non-person field as held, so an unchecked pseudonym passed once its
field became a person field.

Candidate rule: an exemption for already-held values counts only values held in fields of the same checked kind; a
value held elsewhere was never checked and gives no exemption.

Resolution in run: only person fields of the tip count as held; valueOfAnotherKindIsNotHeld fails without the fix.
