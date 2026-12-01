envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:24:35Z

# Candidate lesson: the solution outline cited "open question 4" but had no Open Questions section

Source: Q-Gate finding 64824b (phase 3-outline, triage), plan plan-27-forms-stages.

## Observation

Deliverable 3 (DocumentTransitions.java) placed the cross-file stage checks "per the outline's open question 4", and the Approach said the open points go to the operator in one batch, but solution_outline.md had no Open Questions section and listed no numbered points. The placement was therefore undecided in the document phase-4-plan reads. The operator answered it on 2026-12-01: the check lives in the DocumentTransitions.Definition constructor and throws IllegalArgumentException naming the key path.

## Candidate rule

An outline that refers to a numbered open question must carry the Open Questions section with that number and its default answer; once the operator answers, write the decision into the deliverable and drop the reference, so task planning never depends on a question that only exists in the conversation.
