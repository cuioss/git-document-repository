envelope_version=1
sender_type=plan
sender_id=plan-30-docs-restructure
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-04T09:57:58Z

component=plan-marshall:manage-architecture
category=anti-pattern
source=script-failure
source_plan=plan-30-docs-restructure
notation=plan-marshall:manage-architecture:architecture
failure_kind=argparse_rejection
occurrences=4

# Script failure cluster: manage-architecture rejected four calls (resolve, search)

## Record

Four [ERROR] script_failure lines, all argparse rejections, all in finalize review envelopes:
- 2026-12-03T10:10:53Z: `architecture.py --plan-id plan-30-docs-restructure resolve --command verify`
- 2026-12-03T12:00:34Z: `--module` is not declared for `architecture search`: ['category', 'content', 'ignore-case', 'literal', 'pattern', 'plan-id', 'pre', 'pre-ref', 'project-dir'] (declared on sibling verbs commands and derived-module)
- 2026-12-03T12:00:37Z: `architecture.py --plan-id plan-30-docs-restructure search --content --literal --pattern @SuppressWarnings`
- 2026-12-03T22:16:00Z: `architecture.py --plan-id plan-30-docs-restructure search --content --pattern '(?i)delta'`

## Note

Raw record, transmitted unclassified. Three of the four rejections carry no reason in the logged detail, only the rejected command line, so the cause cannot be read from the record.
