envelope_version=1
sender_type=plan
sender_id=plan-23-signers-scoped-by-path
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-15T12:31:53Z

# Candidate lesson: copied rules and lists, and one parser reused across contexts with different validity rules

**Cluster:** a single source of truth was not derived from

**Recurring defect:** A rule or set that is defined in one place was restated literally in another place, or one parser was reused for a second file whose validity rules differ.

- `7d0663` (StoreReferences.java:112): `FETCH_REF_SPECS` repeated the namespaces of `PUSH_REF_SPECS` as a literal. Fixed TASK-13 by deriving it.
- `869ef8` (StoreReferencesTest.java:148): the test repeated the same set and compared sources and destinations separately. Fixed TASK-13 with derived complete mappings.
- `a1710b` (BranchHold.java:882): the merger-refusal rule (`IllegalStateException | IllegalArgumentException` on JGit 7.8.1) was copied from `InCoreMerger.mergeParsed`. Fixed 0cded32b with the shared `InCoreMerger.attempt` in git-core.
- `a8a559` (functional review, D2.R1): VerifyAnchors read the anchor allowed-signers file with the commit-signing parser. A `paths` restriction, which GDR-STORE-26/18 forbid for anchor keys, was therefore accepted. Fixed TASK-11.

**Shape:** Three of the four were raised under the repository's CodeRabbit path instruction "treat a hardcoded list that must mirror a set defined elsewhere as a defect unless it is derived from that source". The fourth is the mirror case: one parser shared by two files whose rules diverge.

**Proposed corrective rule:**
1. A new constant, test expectation or catch clause that mirrors a set or rule defined elsewhere must be derived from that definition. If the definition is in a lower module, move the shared logic there; the owner's repository-pattern rule already prefers one shared implementation in git-core.
2. When a parser gains an option that is valid in one file but not another, every call site must state which variant it uses, and the deliverable must carry a test per file for the option.

**Classification:** left to the orchestrator.
