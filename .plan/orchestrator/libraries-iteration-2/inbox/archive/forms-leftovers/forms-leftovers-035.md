envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:57Z

# Candidate lesson: code-review verdict refused because a blocking finding was unreachable

- Source: Q-Gate finding 775564, phase 6-finalize, code-review-state verdict_refused, severity warning, resolution accepted (operator close)
- Component: plan-marshall:phase-6-finalize (code-review)

The verifier marked F1 unsupported: RepositoryRegistry.of refuses both scp-like remotes, so no load reaches the path.
F2-4 held. The operator chose "fix the text then close"; simplify and functional review were not repeated for a
text-only commit.

Candidate rule: a code-review author checks reachability from the public entry points before grading a finding as
blocking.
