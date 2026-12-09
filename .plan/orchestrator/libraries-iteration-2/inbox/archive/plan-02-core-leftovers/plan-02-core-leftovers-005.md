envelope_version=1
sender_type=plan
sender_id=plan-02-core-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-09T19:59:49Z

component=git-core
category=bug
source=pr-comment abc561 (PR #137, coderabbitai, resolution fixed, fix commit f321e2d)

# A structure test that iterates found records cannot fail on an empty unknown nested class

## Observation

The new `GitCoreLogMessagesTest` collected the records of each nested class of the `LogRecord` holder and validated
the level name only for classes that produced a record. An empty nested class with an unknown level name (for
example `NOTICE`) added no entry, so the unknown-level guard never ran, contradicting the design text that an unknown
nested class fails validation. Fixed in-run: the test checks the name of every nested class, whether or not it holds
a record, and the deliberately broken holder has an empty unknown-level class.

## Rule

When a test guards a structural rule over a set of members, iterate the members themselves, not the items derived
from them, and prove the guard fires with a negative fixture that is exactly the scenario the guard exists for
(here: an empty unknown class, not only an unknown class with records).

## Where it applies

The log-message identifier tests of every module (`GitStoreLogMessages`, `GitFormsLogMessages`,
`GitTimestampLogMessages`, `GitDirectoryLogMessages`) if they copy this test, and other reflective structure tests.
