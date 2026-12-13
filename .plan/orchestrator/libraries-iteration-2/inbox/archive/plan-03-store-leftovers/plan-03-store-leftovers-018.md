envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:13Z

# Candidate lesson: verifier refused a criterion because the cited test covered a different operation

- Source: Q-Gate finding 482a17 (phase 6-finalize, functional-review-state, rule verdict_refused, severity warning, resolution accepted)

## Observation

D2.C3 was not shown: bind() writes for a pair with no entry and no login, but the cited test covered pseudonym/create only. The operator closed the functional review at d578b1b, deciding that bind() keeps needing no prior login().

## Possible rule

When a criterion names several entry points (pseudonym, create, bind), the author verdict must cite a test per entry point; one representative is refused.
