envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:18:16Z

# Candidate lesson: outline named a test and a method that do not exist

- Source: Q-Gate finding 54546a, phase 3-outline, severity warning, resolution taken_into_account
- Component: git-forms (deliverable 4)

Deliverable 4 named test numberedEntryComparedWithHighestRelease (real name: numberedEntryComparedWithHighestVersion)
and method TransitionContext.latestReleaseHolds (real name: latestVersionHolds), hedged with "or its successor".

Candidate rule: an outline that names a symbol must resolve it against the base source; a hedge such as "or its
successor" signals an unverified name and should be replaced by the verified one.

Resolution in run: real names carried into TASK-7 and TASK-8.
