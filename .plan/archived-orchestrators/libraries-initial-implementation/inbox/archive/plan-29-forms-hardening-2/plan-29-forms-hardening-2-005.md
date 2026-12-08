envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:42:41Z

# Candidate lesson: NestingDepthTest probe could pass without a successful probe

Source: review-bot finding cb6e8f (coderabbit, PR #92, NestingDepthTest.java:362), resolution fixed (TASK-10).

Observation: `longestChainThatValidates` always returned a value below 127; if every probe overflowed it returned the untested sentinel `1`, and the assertion that a shorter chain validates still passed.

Fix applied: a successful probe (`ValidationResult.Valid`) is asserted before its chain length is used as the lower bound.

Possible rule: a search helper in a test must not return an untested sentinel; assert that the bound it reports was actually observed.
