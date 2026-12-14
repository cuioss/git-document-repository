envelope_version=1
sender_type=plan
sender_id=forms-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T09:19:18Z

# Candidate lesson: functional-review verdict refused for unsupported absence claims

- Source: Q-Gate finding d77378, phase 6-finalize, functional-review-state verdict_refused, severity warning, resolution accepted (operator close)
- Component: plan-marshall:phase-6-finalize (functional-review)

The verifier refused the author's verdict: the D5.C2/C4 absence claims cited only one test line and design.adoc, and
10 blocking findings were open. The operator closed the round after accepting the four weakened_test findings; the
review ran again on head 19bf726e.

Candidate rule: an absence claim in a functional-review verdict cites the search that establishes the absence, not a
single location.
