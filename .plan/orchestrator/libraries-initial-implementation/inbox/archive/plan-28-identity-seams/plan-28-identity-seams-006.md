envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:20:40Z

## Candidate: skills_by_profile undeclared-empty for five module profiles

**Signal:** Q-Gate findings 3bcc67, f070f5, d4be43, eaf576, 838185 (4-plan, all resolved accepted).

**What happened:** The plan phase found `skills_by_profile` undeclared-empty for `git-store.implementation`, `git-store.module_testing`, `git-forms.implementation`, `git-forms.module_testing` and `git-timestamp.module_testing`. Tasks ran with the java skill sets the persona augmentation supplied, so nothing broke, but the same five findings will be raised again by every plan touching these modules until the architecture enrichment declares the profiles (or marks them `minimal: true`).

**Possible rule / action:** this is a project-level enrichment gap, not a plan defect. Declare the java implementation and module_testing skills for git-store, git-forms and git-timestamp in the architecture data once, so later plans stop re-raising and re-accepting the same findings.

**Classification:** left to the orchestrator (likely a one-off project action or an owed architecture hint rather than a lesson).
