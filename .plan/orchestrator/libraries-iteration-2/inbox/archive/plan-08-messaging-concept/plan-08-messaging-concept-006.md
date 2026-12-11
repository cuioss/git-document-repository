envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:45:39Z

component=doc-writing
category=anti-pattern
source=qgate 6-finalize 001723 (functional-review residual D3.R1)

# An exclusive "only" claim must be limited to the category it governs

## What happened

GDR-MSG-8 said a channel must receive "pseudonyms and the recipient address only". Read literally that excludes the
subject, text, link and attestation a channel needs. The intended scope was data about persons. The same defect class
recurred in the bot review (comment b02ade: the data-protection concept said an entry stores "only" some fields while
it also stores subject-hash, confirmed and since).

## Rule

When writing "only" or another exclusive claim in a requirement or concept, name the category it restricts (for
example "of the data about persons, only ...") and check it against everything else the same object carries.
