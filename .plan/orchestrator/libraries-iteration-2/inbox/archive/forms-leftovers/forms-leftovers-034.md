envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:54Z

# Candidate lesson: documents denied a conflation the key computation performs

- Source: Q-Gate finding bfdb10, phase 6-finalize, code-review, severity error, resolution accepted (operator: fix the text, then close)
- Component: git-forms (KindConfiguration.java:302-306)

The documents denied that relative and absolute scp-like paths are conflated; the key computation conflates them. The
code path is unreachable because RepositoryRegistry refuses every scp-like remote, so only the text was corrected.

Candidate rule: a document describes what the code does even on unreachable inputs, or states that those inputs are
refused upstream and where.

Resolution in run: text corrected at 0830fdf8; operator closed the code-review round.
