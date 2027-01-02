# WS-08: Findings of the quality report

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

`doc/quality-report/` (#230 `9742172c`) is a review of code, tests, documents and security at `7169aa74`: 13 findings of severity high, 95
medium, 247 low, 40 without a defect. The operator took the high ones into this epic on 2026-12-25; the medium ones are planned afterwards,
grouped by their shared cause; a low one is fixed only where a plan rewrites the same place.

## Scope

- In scope: the high findings (PLAN-33 to PLAN-35), then plans for the medium ones. Each plan marks what it fixed in the report.
- Out of scope: new features; the report's questions to the owner that no staged plan needs.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-33, 34, 36 to 42 | shipped | landings/ of each |
| PLAN-35-one-bad-input-stops-nobody | shipped | #262, landings/PLAN-35.md |
| PLAN-43-rollover-closing-and-listing | shipped | #268, landings/PLAN-43.md; the majors of PLAN-37 |
| PLAN-44-unreadable-person-entry | shipped | #266, landings/PLAN-44.md; DIR-A-1 |
| PLAN-45-transfer-deadline-and-clone-owner | shipped | #272, landings/PLAN-45.md; SEC-A-1 (part of `git-core`), SEC-A-2 |
| PLAN-46-refused-matches-and-anchor-notes | shipped | #276, landings/PLAN-46.md; the majors of PLAN-35 |
| PLAN-48-anchoring-reports-what-it-finds | shipped | #279, landings/PLAN-48.md; STORE-E-1 to 6, 8, 9, 18, TS-1 |
| PLAN-49-workflow-rules-and-output-checks | shipped | #280, landings/PLAN-49.md; FORMS-A-2, 3, 4, 7, 8, NEW-forms-a-1, FORMS-C-1 to 5, SEC-C-1, DOCS-1 |
| PLAN-50-malformed-trees-and-merge-base | shipped | #278, landings/PLAN-50.md; CORE-B-1, CORE-B-4, m1 to m3 of landings/PLAN-45.md |
| PLAN-51-draft-expiry-and-leftover-locks | shipped | #286, landings/PLAN-51.md; STORE-B-1, 4, 5, 6, 7, SEC-B-6, SEC-A-7 |
| PLAN-52-schema-limits-and-personal-data | shipped | #289, landings/PLAN-52.md; FORMS-B-3, B-4, B-5, B-6, B-18, SEC-C-3, SEC-D-3 |
| PLAN-53-duties-and-messages-before-a-binding | shipped | #285, landings/PLAN-53.md; SEC-C-4, DOCS-2, DOCS-3, SEC-B-5, DIR-A-5 |
| PLAN-55-checked-reference-listing | shipped | #293, landings/PLAN-55.md; the majors of PLAN-51; SEC-B-7, STORE-C-2, STORE-C-6 |
| PLAN-56-damaged-reference-stops-its-own | shipped | #297, landings/PLAN-56.md; the majors of PLAN-55; NEW-STORE-D-1 |
| PLAN-57-schema-budget-holds | shipped | #298, landings/PLAN-57.md; the majors of PLAN-52; the rest of FORMS-B-3 |
| PLAN-60-faults-are-visible | shipped | #308, landings/PLAN-60.md; the majors of PLAN-56; STORE-C-1, STORE-C-3, STORE-C-4; the cost of opening an index |
| PLAN-61-lost-answer-repeats-nothing | shipped | #305, landings/PLAN-61.md; STORE-A-1, NEW-STORE-A-1, STORE-A-5, STORE-A-9; a signature verified by commit id |
| PLAN-62-ci-checks-read-what-they-judge | shipped | #310, landings/PLAN-62.md; the major of PLAN-59; SEC-B-4, SEC-B-8; m1 of PLAN-49, m1 of PLAN-58 |
| PLAN-65-what-a-save-and-a-finalize-take | shipped | #314, landings/PLAN-65.md (one major); STORE-A-2, A-3, A-4, B-2, B-3, D-2, NEW-CORE-B-1, SEC-B-2 |
| PLAN-66-proofs-read-once-and-refusals-tested | shipped | #315, landings/PLAN-66.md; the cost of `VerifyAnchors`; STORE-D-3, TEST-2; small gaps of PLAN-59 and PLAN-60 |
| PLAN-67-a-draft-drops-no-file-unseen | staged | the majors of PLAN-64 and PLAN-65, m1 of PLAN-64 |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
