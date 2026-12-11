envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:45:36Z

component=doc-writing
category=improvement
source=qgate 6-finalize a4d7b0 (functional-review residual D1.R1)

# Check sentence length in new ADRs before review

## What happened

ADR 0014 had two sentences over 25 words (around lines 21-22 and 202-203). The functional review raised it as a
residual. The finding was closed when the verifier accepted a verdict with no blocking finding, so whether the
sentences were split is not recorded in the finding.

## Rule

Before handing a new ADR or concept to review, check each sentence against the repository's writing rules
(`doc/README.adoc`), including the sentence length limit, so the review does not spend a round on it.
