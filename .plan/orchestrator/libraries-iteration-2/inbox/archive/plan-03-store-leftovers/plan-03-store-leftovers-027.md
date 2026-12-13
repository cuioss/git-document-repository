envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:52Z

# Candidate lesson: extending.adoc claim held true by the author but contradicted by code

- Source: Q-Gate finding 55a7b8 (phase 6-finalize, functional-review-state, rule verdict_refused, severity warning, resolution taken_into_account)

## Observation

SR3 graded extending.adoc:79 holds=true, but saveUnbound:1339 draws a pseudonym (SR1 grades that claim false) and a nested listener write gets the hold. F7 blocking also barred close; the round was full. The verifier later accepted the verdict with may_close=true at 58ce64c.

## Possible rule

Grade documentation claims about identity holds against each call path (unbound save, nested listener write) before marking them true; contradictory grades across claims in one verdict get refused.
