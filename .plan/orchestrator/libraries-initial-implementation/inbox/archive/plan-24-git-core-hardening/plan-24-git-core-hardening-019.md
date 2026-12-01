envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:16:38Z

# Q-Gate (outline): shared test files written by unordered deliverables

Source: Q-Gate outline finding 524ad5 (profile overlap of deliverable 5, warning, taken into account), plan-24-git-core-hardening.

## Record

Deliverable 5 (test only) wrote `JGitWorktreeOperationsTest.java` and `JGitRepositoryOperationsTest.java`, which were already in the module_testing scope of deliverables 2, 3 and 7. Deliverable 6 also wrote both. `JGitRepositoryOperationsTest.java` was replaced by deliverables 3, 5, 6 and 7, and deliverable 7 had no dependency on 5 or 6. The fix folded the 2b and 2c tests into deliverables 2 and 3, and ordered the rest: 4 depends on 1, 2 and 3; 7 depends on 4; 6 depends on 5 and 7.

## Candidate lesson

In a hardening plan, many deliverables touch the same few large test classes. Before the outline freezes, list every file written by more than one deliverable, and either give each file one owner or chain the deliverables with explicit `depends` so the writes are ordered. A test-only deliverable should add tests to the deliverable whose behaviour they pin, not open a second writer on the same file.
