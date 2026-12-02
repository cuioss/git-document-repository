envelope_version=1
sender_type=plan
sender_id=plan-16-directory-login-lifecycle
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-02T12:48:08Z

# Candidate lesson: dependent fix tasks and the whole-tree build timeout

Source: plan-16-directory-login-lifecycle, phase 5-execute fix-task chains.

Two execution frictions recurred:

1. The per-task commit rule conflicts with dependent fix tasks: when a chain of fix tasks only builds green as a
   whole, committing after each task either commits a red intermediate state or forces the chain-tail commit rule
   (commit once at the last task of the chain). Which rule applies was decided ad hoc.
2. The whole-tree build wrapper defaults to a 300 s timeout, which the full reactor verify of this repository
   exceeds. Passing `--timeout 540` keeps the run inside the 600 s Bash ceiling.

Suggested rule: state up front, in the task plan, which fix tasks form a chain committed at its tail; and pass an
explicit wrapper timeout (here 540 s) below the Bash ceiling for whole-tree builds instead of relying on the
300 s default.
