envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:57Z

component=git-store
category=bug
source=pr-comment finding 81e3dc (PR #109, coderabbit, resolved fixed)

# Usage guide missed the shallow-history INCOMPLETE of anchor verification

## What happened

`AnchorVerification.verifyAnchors` returns `INCOMPLETE` with the detail `anchors: history is shallow` for a shallow
repository. The guide named the shallow case only for `SignatureVerification.verify`.

## Fix applied in the run

The `INCOMPLETE` row now names it beside `SignatureVerification.verify`.

## Rule

When two verification entry points share an outcome, enumerate the causes per entry point from each one's code; do not
document one and assume the other matches.
