envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:20:33Z

## Candidate: a rename sweep must match every spelling of the term

**Signal:** Q-Gate finding 4afac2 (3-outline, scope_criterion_validator under_coverage, warning, resolved taken_into_account), component deliverable-5.

**What happened:** The closing sweep of deliverable 5 matched `step-up` and `StepUp` case-insensitively but not the underscore form `STEP_UP` (`STEP_UP_REQUIRED`, `STEP_UP_DETAIL`). That form occurred in DocumentTransitions.java, FormsOutcome.java, TransitionOutcomes.java, GitFormsLogMessages.java, git-forms/doc/LogMessages.adoc, general.adoc, git-forms.adoc and three git-forms tests. A leftover identifier or table row would have passed the sweep that success criterion 4 relied on. The alternation was widened to `step.?up` under `--ignore-case`.

**Possible rule:** when a success criterion is proved by a term sweep, write the pattern to cover every spelling the term takes in code and docs: kebab-case, camelCase, PascalCase and UPPER_SNAKE (for example `step.?up` with ignore-case), and check the pattern against a known occurrence of each form before relying on it.

**Classification:** left to the orchestrator (outline-authoring lesson; caught before execution).
