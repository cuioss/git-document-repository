envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:14:18Z

# Case-fold path check: review rounds found one Unicode edge case after another

Source: Q-Gate code-review findings 558140 (final sigma) and 4baf80 (dotted I), 6-finalize, plan-24-git-core-hardening; dispatcher observation (1).

## What happened

A new duplicate-path refusal in `git-core` `InCoreWriter.comparisonKey` compares paths without regard to case. Each review round found a new Unicode case the key got wrong:

- Round 1 (558140): `String.toLowerCase(Locale.ROOT)` applies the context-sensitive final-sigma rule, so `ΑΣ/x` and `ασ/y` got different keys and both were written. Fix: fold per code point with `Character.toLowerCase(int)` after normalisation.
- Round 2 (4baf80): folding after NFC gave `I+U+0307` (composes to U+0130, key `i`) and `i+U+0307` (no composed form) different keys. The reverse over-refused U+0130 against `i`. Fix: NFD first, fold per code point, recompose. The specification now says the check is a simple per-code-point fold and not a full Unicode case fold.

Each round moved the head and re-ran every head-dependent gate (simplify, functional review, code review, pre-push quality gate, CI, review bots).

## Candidate lesson

Only a full Unicode case folding (CaseFolding.txt, status C+F) is complete, and the JDK has none. A hand-built case-insensitive comparison will keep failing on new edge cases. When a plan adds one, decide in the outline which fold is meant (simple per-code-point after NFD, or full fold through a library). Write the chosen limit into the specification, and test against the known traps (final sigma, dotted and dotless I, ligatures, German sharp s) in the first round. Do not find them one at a time in review.
