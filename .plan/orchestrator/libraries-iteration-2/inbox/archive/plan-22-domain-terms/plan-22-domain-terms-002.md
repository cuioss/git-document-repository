envelope_version=1
sender_type=plan
sender_id=plan-22-domain-terms
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T08:26:27Z

## functional-review flags pure renames as weakened tests

16 `weakened_test` Q-Gate findings (6-finalize: a660be, b35d46, 58f9fb, 8d0496, 971d96, eb1b61,
f7e11a, 3cd574, 38a580, 6551be, 67e8b1, 9c785c, ba7431, 8a950e, ba9531, 263456) reported
assertions as gone when test methods and files had only been renamed. All were blocking until
the operator accepted them. Assertion counts per method were equal across 53 test files.

In the same round the review author cited `GitFormsLogMessages.java:215` for a file of 81 lines
(finding 65d081, `verdict_refused`); the second party caught it.

Candidate: the weakened-test check should follow renames of methods and files.
