envelope_version=1
sender_type=plan
sender_id=plan-27-forms-stages
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T18:25:04Z

# Candidate lesson: ConditionReader hard-coded the numeric classes that DataNode already defines

Source: pr-comment finding 58d438 (coderabbit, Minor, PR 100, ConditionReader.java:107), resolution fixed by TASK-19 (commit 6c53373).

## Observation

ConditionReader.isScalar listed the numeric types itself, mirroring DataNode.isOfDataModel and DataNode.canonicalNumber. If the data model gains a numeric class, condition literals of that class would stay rejected while document data accepts them. The review bot cited the repository's path instruction that a hard-coded list mirroring a set defined elsewhere is a defect unless derived from that source. The fix derives the numeric part from DataNode.canonicalNumber; null stays rejected and behaviour is unchanged.

## Candidate rule

When new code in git-forms classifies values of the data model, call the DataNode predicate instead of restating the class list; the code review checklist should apply the existing "mirrored list" path instruction before the PR, not leave it to the review bot.
