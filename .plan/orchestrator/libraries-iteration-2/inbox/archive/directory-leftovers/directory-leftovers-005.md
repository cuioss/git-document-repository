envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T12:08:10Z

# Regex with overlapping optional groups backtracked quadratically under the write lock

Source: PR #156 review by CodeRabbit, finding 6ad0ec (PersonYaml.java:62), fixed in 2426acaa (possessive quantifiers).

Defect: `EMPTY_FLOW_SEQUENCE` = `[ \t]*\[[ \t]*\]([ \t]+#[^\r]*)?[ \t]*\r?`. The optional comment group and the trailing `[ \t]*` can match the same whitespace, so a malformed line (`[]`, a comment with a long run of spaces, a stray `\r`) makes `matches()` fail in quadratic time. The match runs during the erasure check, which holds the store's write lock, so one malformed line blocks other operations.

Defect pattern: a regex over repository content (untrusted input) with two adjacent quantifiers that can consume the same characters.

Candidate rule: regexes applied to stored document content use possessive quantifiers or mutually exclusive alternatives, and are tested with a long pathological input under a time bound; avoid running them while holding a lock where possible.

Module: git-directory (PersonYaml).
