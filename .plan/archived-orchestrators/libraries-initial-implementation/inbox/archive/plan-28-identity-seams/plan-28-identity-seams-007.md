envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:20:48Z

## Candidate: specification-reading tests force cross-module task routing

**Signal:** Q-Gate finding c52355 (4-plan, module_mapping_validator test/impl mismatch, resolved accepted).

**What happened:** The git-forms implementation task (TASK-5) also edited `doc/specification/general.adoc` and `doc/specification/git-forms.adoc` (module: documentation), while its sibling test task (TASK-6) is in git-forms. The routing was intentional: `FormsOutcomeSpecificationTest` reads those two specification fragments, so the outcome rename had to land with the git-forms production code or the tests would fail. The validator flagged it because `doc/developer/test-impl-mapping.adoc` does not exist, so no row explains the pair and a strict module match is required.

**Possible rule / action:** in this repository, tests that read the specification couple a module's code to `doc/specification/*.adoc`. When an outcome or term in such a specification changes, put the specification edit in the same task as the code. Adding `doc/developer/test-impl-mapping.adoc` with a row for this coupling (git-forms tests -> general.adoc, git-forms.adoc; likewise for git-store if it has such tests) would let later plans pass the validator without an accepted finding.

**Classification:** left to the orchestrator (project knowledge; possibly an owed architecture hint rather than a lesson).
