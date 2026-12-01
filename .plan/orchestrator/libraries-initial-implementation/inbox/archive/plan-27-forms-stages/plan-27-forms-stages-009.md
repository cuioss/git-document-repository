envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:25:12Z

# Candidate lesson: the GDR-FORMS-2 gate wording left out split parts that belong to no stage

Source: pr-comment finding 9bd8b4 (coderabbit, Minor, PR 100, doc/specification/git-forms.adoc:220), resolution fixed by TASK-20 (commit 6e0d6bf).

## Observation

The GDR-FORMS-2 bullet and the matching bullet of doc/concepts/schema-driven-documents.adoc described the required check at the gate as covering the document part and the applicable stages only, while the Schema Validation section of the same specification (and StageChecks.applicableOnly) also keeps every split part that belongs to no stage. The functional review had flagged the same narrowing in the class Javadoc of TransitionStep and StageChecks as advisories. Documentation wording only.

## Candidate rule

When a rule is stated in more than one place (requirement bullet, concept bullet, design section, class Javadoc), check each restatement against the full partition of cases (here: document part, applicable stage, not-applicable stage, split part of no stage) before the PR; a summary that names only some members reads as excluding the rest.
