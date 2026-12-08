envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:24:50Z

# Candidate lesson: implementation tasks that also own documentation files trip the test/impl module-mapping validator

Source: Q-Gate findings 7868f8 (deliverable 1) and f6fb4c (deliverable 5), phase 4-plan, module_mapping_validator, plan plan-27-forms-stages.

## Observation

- Deliverable 1: test task 2 (FormsOutcomeSpecificationTest, module git-forms) is paired with implementation task 1, which declares doc/concepts/schema-driven-documents.adoc, doc/specification/git-forms.adoc and doc/specification/general.adoc (module documentation) beside FormsOutcome.java.
- Deliverable 5: test task 10 (StageGateTest, module git-forms) is paired with implementation task 9, which declares AGENTS.md (module git-document-repository) and doc/concepts/module-structure.adoc (module documentation) beside TransitionStep.java and StageChecks.java.
- doc/developer/test-impl-mapping.adoc does not exist, so no mapping row covers either pair. The operator accepted both as intentional (documentation-only extras, no mapping document created).

## Candidate rule

In this repository a deliverable regularly changes the specification, the concept and AGENTS.md together with the Java code. Either keep documentation files in a separate implementation task from the code that a test task pairs with, or record the accepted pairing once (for example a mapping row) so the validator does not raise the same finding on every plan.
