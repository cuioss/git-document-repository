envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:24:42Z

# Candidate lesson: module git-forms has no skills_by_profile, so phase-4-plan raised two Q-Gate findings the operator had to accept

Source: Q-Gate findings 05c624 (git-forms.implementation) and 8aaf97 (git-forms.module_testing), phase 4-plan, plan plan-27-forms-stages.

## Observation

Both findings report an undeclared-empty skills_by_profile for module git-forms; tasks were created with persona-resolved skills only. The operator accepted both on 2026-12-01 ("tasks carry the persona-resolved Java skills the spec names; architecture enrichment is run separately by the operator"). The finding text names the two remedies: run architecture enrichment, or declare the profile deliberately minimal.

## Candidate rule

Before the next plan touching git-forms (or any module whose skills_by_profile is still empty), run the architecture enrichment for that module or declare the profile minimal, so phase-4-plan does not stop on the same two findings again. This is an owed project-configuration action rather than a code defect.
