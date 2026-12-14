envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T12:08:17Z

# JGit tree walks over a malformed tree throw ArrayIndexOutOfBoundsException past IOException-only catches

Source: PR #156 review by CodeRabbit, finding 445460 (ExplicitSave.java:1246). Fixed in 95b48db8 for the save step's view reads (`AttemptView.baseFiles` and `paths`), with `SaveStepTest.brokenTreeOfTheTipFailsTheReadOfTheStep`. The same throw on the commit-write path predates the PR and is reported, not fixed (PR body, "Limits of what is delivered").

Defect: a tree that ends inside an entry makes JGit's `CanonicalTreeParser` throw `ArrayIndexOutOfBoundsException` during a `TreeWalk`. New code that walked trees caught only `IOException`, so `save` threw to its caller instead of returning `NotSaved(FAILED)`. `StoreIndex.files` already converted this case to `CorruptObjectException`; `CommitParsing` does the same for commits.

Defect pattern: new JGit tree-walk code did not reuse the module's existing conversion of JGit's unchecked parse failures.

Candidate rule: every new `TreeWalk` / tree-parser use in git-store goes through the shared conversion to `CorruptObjectException` (as `StoreIndex.files` and `CommitParsing` do). Open follow-up: the write path (`InCoreWriter` under a save with no step or a step that does not read the broken part) still throws.

Module: git-store (ExplicitSave), possibly git-core (InCoreWriter).
