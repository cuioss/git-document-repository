envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:24:13Z

# Candidate lesson: a "never overwrites" guarantee in spec and Javadoc outlived five code review rounds because the restore it describes is not atomic

Source: Q-Gate findings of phase 6-finalize (code-review), plan plan-27-forms-stages, PR 100.

## Observation

The stage operations (complete, reopen) stage a part into the author draft and restore the draft when the operation is refused. Code review raised one finding per round on that restore, each a new facet of the same design:

- 8f580f (round at c7bbf36): complete/reopen rebuild the part from the tip and drop draft edits.
- f31837 (round at 41f0076): a refused complete leaves the staged completion in the draft (DraftStaging.java:156-161).
- fe6242 (round at e5197db): the restore overwrites a draft write made during the save; it must be conditioned on the draft tip and the staged content.
- 9a14b5 (round at 8453c74): the restore writes the held file back as 100644 and loses an executable or symlink mode.
- b93128 / d6b763 (rounds at 8453c74 and 12f9678): doc/specification/git-forms.adoc:973 and the public Javadoc of DocumentTransitions.complete/reopen promise the restore never overwrites a later draft write, while the check and the draft write are not atomic (the store has no draft compare-and-swap); only the package-private Javadoc of DraftStaging.restore says so.

The code-review loop-back budget (ceiling 3) was breached twice; the operator granted two extra rounds (decision log 2ca05f, 4282fe), and b93128 was finally accepted as a documented limitation before a wording-only fix round.

## Candidate rule

When a specification or public Javadoc states an absolute guarantee ("never", "always") about behaviour that runs against a store without an atomic primitive for it, state the race window in the same sentence where the guarantee is made, not only in package-private Javadoc. Design a compensating write (restore after a refused operation) against concurrent writers and file modes up front instead of hardening it one review round at a time.
