envelope_version=1
sender_type=plan
sender_id=plan-23-signers-scoped-by-path
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-15T12:31:52Z

# Candidate lesson: Javadoc and design prose drift from the implementation it describes

**Cluster:** false self-reports in documentation and Javadoc

**Recurring defect:** Behavioural claims in Javadoc, design.adoc and usage.adoc were written or left in place without checking them against the code paths that implement the behaviour. Q-Gate reviews, code reviews and the review bot each caught some, and every catch cost a fix commit:

- `5c7a50` (functional review): "only BranchHold writes the clone's refs/heads" was false, because ExplicitSave.moveLocal and DocumentFinalization.moveMain write them too.
- `48becb`: usage.adoc said a `paths` line in `anchor.signed.allowed-signers` is MALFORMED, but VerifyAnchors accepted it. The text stated the intended behaviour, not the actual one.
- `701977`: StoreWriter.fetch() Javadoc said "no branch moved" on an unreadable signers file, but deleted branches are pruned.
- `01576c`: AnchorEngine Javadoc still promised INCOMPLETE, although the hold now reports FAILED.
- `0ef5bf`: repository() promised "only checked commits", although unrestricted setups check nothing.
- `02fd87`: usage.adoc omitted refused trees from the merges that the first parent restores.
- `a7406e`: the design.adoc failure table for BranchHold.pushed contradicted ExplicitSave.
- `0ed6c0` (CodeRabbit): GitStoreLogMessages Javadoc documented repair as the only way to release a hold; branch deletion also releases it.
- `e9454e` (CodeRabbit): the design claimed recovery after an observer throws that StoreEvents does not provide for listeners.

**Shape:** Most of these are exclusivity or totality claims ("only", "no", "always", "until") that a later task in the same plan made false. Earlier text was not re-read when behaviour changed.

**Proposed corrective rule:** When a task changes a mechanism, search the touched module's Javadoc and doc/*.adoc for every exclusivity or totality claim about that mechanism and re-verify each one against its callers. The repository's CodeRabbit path instruction already says this: "verify that the mechanism exists in the file that would have to implement it". The task's done-check should apply the same rule, so the review bot is not the first to apply it.

**Classification:** left to the orchestrator.
