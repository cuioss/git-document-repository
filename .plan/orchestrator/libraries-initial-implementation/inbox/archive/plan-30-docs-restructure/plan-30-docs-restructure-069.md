envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:46Z

component=plan-marshall:automatic-review
category=bug
source=pr-comment
source_plan=plan-30-docs-restructure
source_record=74ca47
bot_kind=coderabbit
pr_number=104
resolution=fixed

# Review bot caught: size check does not keep oversized objects out of memory (SignatureVerification.java:246)

## Record

For a loose 17 MiB commit behind a small tag, start avoided parsing the commit, but read still called reader.open before openStream. JGit 7.8.1 allocates the complete loose object below the streaming threshold (default 50 MiB), so the "not loaded" guarantee did not hold for a disk-backed repository. The test's forced 1 MiB in-memory threshold did not cover this case.

## Resolution in the run

Fixed in 4f9bb5b (TASK-19): the verification's own reader carries a stream threshold just above the read bound, so a commit above 16 MiB stored loose, or whole in a pack and read itself, is streamed; a test on a repository on disk covers it. Not covered, and recorded in the git-store design: a commit stored as a delta in a pack, or stored whole there as the delta base of an object the walk reads, is still loaded, and so is the larger object behind a small blob stored as a delta.

## Note

Raw record, transmitted unclassified. Same defect as Q-Gate record 0a369f, which the in-run functional review accepted rather than fixed.
