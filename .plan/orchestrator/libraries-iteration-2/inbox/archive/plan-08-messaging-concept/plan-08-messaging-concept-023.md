envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:50Z

component=doc-writing
category=anti-pattern
source=pr-comment b02ade (coderabbit, PR 148, doc/concepts/data-protection.adoc, fixed in 53f2640)

# A data-minimisation claim must list every stored field

## What happened

The data-protection concept said a bound person entry stores "only" some fields, while the entry also stores
subject-hash, confirmed and since (`PersonYaml.java`). Same defect class as the functional-review residual 001723.

## Rule

Before writing that a record stores "only" certain fields, read the code or schema that writes the record and list
all its fields, or drop the exclusive word.
