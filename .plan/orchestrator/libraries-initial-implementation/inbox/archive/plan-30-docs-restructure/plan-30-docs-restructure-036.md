envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:31Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=0a369f
rule=functional-review
severity=error
resolution=accepted

# Functional review false_self_report: large commit "never loaded" claim does not hold below the JGit stream threshold

## Record

For a file repository, a commit above 16 MiB and below the JGit stream threshold (50 MiB by default) is loaded whole by ObjectReader.open in SignatureVerification.read before its header is streamed (JGit 7.8.1 UnpackedObject.open, Pack.load); it is still reported MALFORMED. The design, the Javadoc, the status lists and the pull request text said it is never loaded. The read path predates the plan; SignatureVerificationOversizedTest lowers the threshold to 1 MiB and cannot see it. [fix_kind correction]

## Resolution in the run

Accepted under the operator's "One last pass" selection of 2026-12-03 (points listed in the pull request as known issues). The later commit 4f9bb5b set a stream threshold just above the read bound (see pr-comment record 74ca47).

## Note

Raw record, transmitted unclassified. A test that lowers a threshold to make a case cheap could not observe the default-threshold behaviour the claim was about.
