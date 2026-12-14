envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T12:07:56Z

# Invalid UTF-8 in erasures.yaml decoded with replacement; the first fix missed a sibling path

Source: PR #156 review by CodeRabbit, two findings on the same defect:

- fc0e06 (PersonYaml.java:705), fixed in 2426acaa: `holdsNoContent` decoded the bytes of a comment-only `erasures.yaml` with replacement characters and accepted an invalid byte as a comment, so `create` could commit an entry instead of returning `MALFORMED`, although `DirectoryYaml` rejects the same file.
- b10281 (PersonYaml.java:682), found in the next review round and fixed in 95b48db8: the `[]`-rewrite path of `erase` still decoded leniently and wrote U+FFFD into the retained comment.

Defect pattern: lenient `new String(bytes, UTF_8)` decoding where the canonical reader decodes strictly, so two readers of one file disagree. The first fix covered only the path the reviewer named; the sibling path in the same class needed a second review round.

Candidate rule: every path that reads a file the canonical reader also reads must decode strictly (CharsetDecoder with REPORT) and refuse on failure. When fixing one lenient decode, search the class and module for every other decode of the same file before pushing.

Module: git-directory (PersonYaml, PersonSave, GitPersonDirectory).
