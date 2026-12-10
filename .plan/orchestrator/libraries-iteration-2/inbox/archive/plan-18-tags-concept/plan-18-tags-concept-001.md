envelope_version=1
sender_type=plan
sender_id=plan-18-tags-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-10T12:48:36Z

component=documentation
category=bug

# A normative rule stated in several documents must define its failure boundary once and match in every copy

## What happened

PR #140 (plan-18-tags-concept) restated search and failure rules across an ADR, two requirement documents and a concept.
The review bot found three places where the copies disagreed or left the boundary undefined:

- ADR-0010 and GDR-STORE-22 said an unreadable source yields `UNAVAILABLE`, while GDR-FORMS-11 said a document the search
  cannot read yields `MALFORMED`. Neither text said which applies when a document's Git object cannot be read
  (two findings, one per side).
- GDR-DIR-14 required the search text to match the plain name and the per-language names, so a match in only the German
  name excluded the entry. The intended rule was "a match in any name is enough"; the same wrong wording sat in the
  concept and in ADR-0013.

All three were fixed in one follow-up commit by drawing the line explicitly (a failed Git object read is an unreadable
source, `UNAVAILABLE`; a document read but not decodable is `MALFORMED`) and by correcting every copy of the match rule.

## Lesson

When a rule that maps a failure to an outcome, or a matching rule, is written into more than one document (ADR,
requirement, concept), first check every overlapping rule for the boundary case where two outcomes could both apply,
and state that boundary in each copy. Write quantifiers ("any", "all", "each") deliberately and check them with one
concrete example (two names, one matching). Before pushing, search the other documents for each restated rule and
make every copy say the same thing.
