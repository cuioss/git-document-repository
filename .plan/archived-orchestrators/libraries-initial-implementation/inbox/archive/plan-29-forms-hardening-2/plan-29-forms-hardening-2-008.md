envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:43:00Z

# Candidate lesson: NestingDepthTest treated any throwable as the stack overflow

Source: review-bot finding ee73b9 (coderabbit, PR #92, NestingDepthTest.java:396), resolution fixed (TASK-12).

Observation: the probe lowered the overflow bound on every throwable of a chain. An unrelated failure (for example an `IllegalStateException` at chain 63) would be read as the overflow, later successful probes could still make the test pass, and a false stack boundary would be printed.

Fix applied: the probe asserts that the throwable is a `StackOverflowError` before it lowers the bound.

Possible rule: a probe that expects one failure type must assert that type; catching any throwable lets unrelated failures pass as the expected one. (Same test as finding cb6e8f: both probes of the helper were too permissive.)
