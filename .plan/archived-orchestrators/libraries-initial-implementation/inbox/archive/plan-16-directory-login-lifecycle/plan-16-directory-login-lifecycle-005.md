envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:48:15Z

# Candidate lesson: fetch and verify a citation before it enters a specification

Source: plan-16-directory-login-lifecycle, specification of the git-directory module (YAML handling).

A citation of the YAML 1.2.2 specification was written from memory, with a section anchor. The first link was
wrong and had to be corrected after review. AGENTS.md already requires that every statement about an external
standard cites the source it was checked against; a citation from memory does not satisfy that rule.

Suggested rule: before a link or section reference to an external standard goes into a specification, fetch the
target and confirm the anchor resolves to the cited content; never write the anchor from memory.
