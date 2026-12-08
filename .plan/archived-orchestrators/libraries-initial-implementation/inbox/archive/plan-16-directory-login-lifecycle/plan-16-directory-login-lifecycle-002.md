envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:47:55Z

# Candidate lesson: a hand-rolled lexical scanner must refuse what it cannot classify

Source: plan-16-directory-login-lifecycle, code-review Q-Gate rounds 1-11 (git-directory, bounded YAML reading).

A hand-rolled scanner for YAML comments needed seven review rounds. Each narrowing of the scanner exposed the next
edge case: quote state carried across lines, block scalars, unbalanced flow collections, a bare carriage return.
Each round patched one case and the next round found another.

The fix that lasted was a conservative scan: it accepts only the input shapes it can classify with certainty and
refuses everything else as a result, instead of trying to model the full grammar.

Suggested rule: when a hand-rolled scanner guards a security or size property over a rich grammar, design it
fail-closed from the first round (classify known-safe shapes, refuse the rest) rather than enumerating the
dangerous shapes one review round at a time.
