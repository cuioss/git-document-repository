envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:55:27Z

component=plan-marshall:phase-6-finalize
category=bug
source=qgate
source_plan=plan-30-docs-restructure
source_phase=6-finalize
source_record=f5912f
rule=code-review
severity=error
resolution=fixed

# Code review finding at doc/requirements/git-store.adoc:280-281: requirement names a JGit call the code avoids

## Record

GDR-STORE-21 required a JGit call that opens the blob; the code deliberately uses another. [fix_kind correction]

## Resolution in the run

Fixed in 5ea566f: GDR-STORE-21 no longer names a call; the design names the calls the code makes.

## Note

Raw record, transmitted unclassified. A requirement that named an implementation call (design text inside a requirement).
