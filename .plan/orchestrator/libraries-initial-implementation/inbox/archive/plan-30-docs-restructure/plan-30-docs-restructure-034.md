envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:28Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=85c6d9
rule=functional-review
severity=error
resolution=fixed

# Functional review false_self_report: GDR-STORE-21 bounded reads stated as implemented while a tag path loads the commit

## Record

The bounded reads of GDR-STORE-21 were stated as implemented in doc/README.adoc, doc/requirements/general.adoc and git-store/doc/design.adoc. For a verified reference that is an annotated tag within the bound pointing at a commit above 16 MiB, SignatureVerification.start (SignatureVerification.java:247-251) peeled the tag before the commit size was asked, which loads the commit (above the JGit stream threshold the verification ends as FAILED instead of one MALFORMED finding). The code was unchanged by this plan. [fix_kind correction]

## Resolution in the run

Fixed in e5d9ecc: the signature verification asks the size of every object behind an annotated tag before parsing it; verify -Ppre-commit green with 3154 tests.

## Note

Raw record, transmitted unclassified. A documentation plan surfaced a pre-existing code defect; the operator asked for the code fix in scope (see records 374035, 3153e8).
