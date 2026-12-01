envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:42:23Z

# Candidate lesson: java.net.URI read '#' in a plain local path as a fragment

Source: review-bot finding a52683 (coderabbit, PR #92, KindConfiguration.java:307), resolution fixed (TASK-9).

Observation: the remote comparison key used `java.net.URI.getPath()` on plain local paths, which treats `#b` in `/repos/a#b` as a fragment. `/repos/a#b` collided with `/repos/a`, so two distinct local repositories with the same collection were refused as MALFORMED. JGit opens the full literal path.

Fix applied: a plain local path is handled with Git path semantics and keeps its literal delimiters.

Possible rule: do not push a plain filesystem path through a URI parser; URI delimiters (`#`, `?`) are literal characters in a Git local path.
