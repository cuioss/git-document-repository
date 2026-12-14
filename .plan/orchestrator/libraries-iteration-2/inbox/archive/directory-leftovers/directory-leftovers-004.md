envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T12:08:03Z

# Javadoc claims about JGit behaviour shipped without a cited, versioned source

Source: PR #156 review by CodeRabbit, two findings, both fixed in 2426acaa (sources cited):

- e9f69d (PersonSave.java:576): Javadoc stated read guarantees (inflation, cached loaders) of JGit `WindowCursor` / `ObjectLoader` without citing the checked source for the pinned version.
- 7901b7 (test ThrowingClone.java:30): the test seam relied on how `Repository.exactRef` calls `getRefDatabase()`, linking only the override, not the JGit implementation it depends on.

Defect pattern: the project rule (AGENTS.md: "Every statement about an external product ... cites the source it was checked against"; CLAUDE.md: "Verify claims about JGit APIs against its documentation or source ... and name the JGit version checked") was not applied to new Javadoc and test-seam comments; the plan's code review did not flag it, the external bot did.

Candidate rule: any new comment or Javadoc that states JGit behaviour names the class and the JGit version checked (currently 7.8.1); include this in the code-review checklist for the modules that wrap JGit, including test doubles that depend on JGit internals.

Modules: git-directory (main and test).
