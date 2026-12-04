# PLAN-33: Documentation currency — concepts, architecture decisions and the JGit citations

epic: libraries-initial-implementation
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Bring the concepts and the architecture decision records back in line with the code, from the currency analysis of 2026-12-01 (six read-only leaves over every
concept, ADR, requirement document and index at `a8a53a7`; the findings are in `epic.md` Open Defects, "documentation currency"). The documents were written
before the code; the core decisions all hold, but eight concepts and eight ADRs carry statements the code has since answered, narrowed, widened or reversed.
Where the TEXT is wrong this plan corrects it; where the CODE is wrong or the question is open it does not change the text to fit and puts the question to the
owner. The requirement statements are corrected in the split of PLAN-30, not here. **PLAN-30 has landed (PR #104, 2026-12-04); held back from `next` until the operator runs the emitted command** (the links of every
concept and ADR change there).

## Deliverables

1. The concepts (`doc/concepts/`), each finding re-read in the code at its file and line before the text is edited:
   `module-structure.adoc` (the "Order" section describes steps that are done or reordered — all six modules exist and `git-timestamp` came before
   `git-directory`; no version is released, `0.1.0-SNAPSHOT`; the root POM manages JGit, JOL, `snakeyaml-engine` and `json-schema`, not two; the `git-testing`
   bullet omits `DistinctTextGenerator` and the hermetic extension; "git-core takes the push refspec ... as configuration" is wider than the code: the mirrored
   namespaces are fixed; the State column for `git-forms`/`git-directory` after PLAN-27 and PLAN-16);
   `storage-engine.adoc` (the third collection kind `MAIN`, the clone-only `refs/applied/` reference, the in-process locks beside the compare-and-swap, expiry is
   called by the application not scheduled, open question 1 answered by `ConcurrentWritersTest` and the "a few megabytes ... to be confirmed" estimate by
   GDR-NFR-1 and `IndexFootprintTest`);
   `git-as-document-persistence.adoc` (open question 1 closed, JGit citations);
   `data-protection.adoc` (first login, binding, prefilled entries and erasure are written in the present tense and are planned until PLAN-16 has landed; the
   table cell says the erasure records "pseudonym and date" while the section says memberships too; "the whole repository is deleted" is the operator's act, the
   libraries only carry the retention period);
   `directory-and-catalogs.adoc` (**major**: catalogs are NOT "schema-driven git-forms documents with no mechanism of their own": `git-directory` has its own YAML
   reader and own role and team rules and uses `git-forms` only to validate application catalog entries, there is no workflow, and NO catalog write operation
   exists or is planned — the rule "retire, never delete" is unenforced; application catalogs are configured by name, list file or directory and schema at any
   repository-relative path, not only under `catalog/`; `erasures.yaml` holds memberships; open questions 1 and 3 partly answered by `git-directory.adoc`);
   `schema-driven-documents.adoc` (PDF output is not built, the "see below" for `gdr-split` has no target, the link check is done by `git-forms` (`LinkTargets`) not by
   the store, deadlines also read the commit history of the state, "any validator that supports Draft 2020-12 can check the same data" is true of the data but the
   library accepts a subset of schemas, open question 1 (form renderer) belongs to the application, open question 2 stays open);
   `evidence-and-companion-stores.adoc` (a KMS or HSM key source does not ship, the checkpoint interval is a configuration key `anchor.checkpoint-interval`);
   `identity-and-signing.adoc` (open question 2 answered by ADR-0009, the JGit version named).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
2. The decision records (`doc/adr/`): the owner decides at the outline HOW an accepted record is corrected (the records carry a one-line banner today when a later one amends
   them); proposed: an accepted ADR keeps its decision and its history, a superseded passage is struck or rewritten with a dated note and the metadata
   (`summary`, `tags`, `Status`, `supersedes`) is corrected, because tooling scans them. **ADR-0005** (the Decision still prescribes the trailers `Actor-Issuer`, `Auth-Time`,
   `Auth-Context` and an MFA step-up default that ADR-0009 and the code replaced with the application's attestation and a `verify-identity` callback, default for
   `release` only; the metadata summary and tag `step-up`; the link label "step-up per transition"; "the default anchor provider `signed`" — no provider is the default, without
   `anchor.provider` nothing is anchored); **ADR-0006** (erasure records memberships; the interface has `save`, `saveUnbound`, `unbound`, `bind`, `erase`; retention is the
   operator's act; the `ServiceLoader` instance is unconfigured and the application passes its own); **ADR-0008** (**major**: JSON is rejected for YAML's block scalars but the
   canonical writer double-quotes every multi-line string with `\n` escapes (`YamlWriter` 42-46) — the decision stands, its stated reason does not; `{{>name}}` inserts a fragment,
   nothing is HTML-escaped; and `git-directory` has a second, hand-written, comment-preserving YAML emitter, `PersonYaml` (PLAN-16, 742 lines, verified by reading back against the reader), which the record does not mention: state it, or decide with the owner whether the one canonical writer is the rule); **ADR-0001** ("safe without application-level locks": writers are serialised by in-process locks and the compare-and-swap carries cross-process
   correctness; "a squash merge in core": a save replays path-level edits and only the release calls `InCoreMerger`); **ADR-0003** (the clone-only `refs/applied/` reference);
   **ADR-0009** (its claim that it is the one document that names the protocol terms becomes true when ADR-0005 and ADR-0006 are corrected, or is reworded);
   **ADR-0007**, **ADR-0002** and **ADR-0004** hold and are not touched except for links and the JGit version.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
3. The JGit citations: every "checked against JGit 7.8.0 (tag v7.8.0.202609011348-r)" in the concepts, ADRs and `doc/clients/pm-mcp-core.adoc` is re-checked against JGit
   7.8.1.202611041320-r (the version in `pom.xml` 46, since #62) at the source or documentation it cites, and either updated with the version named or kept
   with the reason the older source is the one that matters; the stale comment above the dependency in `pom.xml` 42 is corrected (a comment, no behaviour). The
   requirement documents' citations under `doc/requirements/` are re-checked here; those of the module design documents PLAN-30 moved are re-checked by PLAN-34.
   Also the documentation defects PLAN-30 left for later that sit above the modules (PR #104 body): the status lists of `doc/README.adoc` do not name GDR-STORE-20 as
   built and name GDR-STORE-19 without its open defect; `doc/clients/pm-mcp-core.adoc` has one link that targets a design for a requirement fact; the requirement
   documents still carry test, decision and implementation text (GDR-GEN-1 in particular) and open-defect `NOTE:`s that name no place tracking them; GDR-STORE-21
   is met in part with no `NOTE:` under it; GDR-GEN-5 is not written as "must" statements (a requirement change is the owner's word); the "Moved documents" table of
   `doc/README.adoc` is meant to last one release and nothing removes it (record who removes it).
   - Skills: pm-documents:ref-documentation, pm-dev-java:java-core
   - Persona: documenter
4. The open questions: for each Open Question of a concept (nine at `a8a53a7`) the analysis said answered, obsolete or still open; the answered ones are closed with a link to
   the answer (a test, a requirement or an ADR), the obsolete ones removed with the decision recorded, the open ones restated with what is known now. Items the owner must decide
   (does an unbound prefilled entry expire; where a catalog change is saved; whether catalogs get a write path at all) are put through the question tool and each
   answer recorded.
   - Skills: pm-documents:ref-documentation
   - Persona: documenter

## Standing Constraints

- Conventions of `AGENTS.md`. Documentation only; the one non-document edit is the comment of `pom.xml` 42. No behaviour change, no dependency, no `.github/project.yml`.
- Every statement about an external product, standard or law cites the source it was checked against; an external citation (GDPR, BDSG, eIDAS, EDPB, RFC, vendor
  documentation) the analysis could not re-read ("not shown by reading") is NOT silently changed or confirmed: it stays, and the PR names which were not re-checked.
- A decision record is corrected so that a reader of it alone gets the current design; what was decided and why stays visible (a dated note, not a deleted history).
- The analysis' findings are leads until re-read: the plan re-reads each against the code at its file and line and records which findings it could not confirm.
- **No test verifies a document** (owner's decision of 2026-12-04, PR #105: such tests are too unstable and cost more than they benefit). This plan adds, requires,
  assumes and extends NO unit test, helper, script, build step or CI integration that reads or checks an AsciiDoc or Markdown file. The review lesson "a rule that a
  spec states needs a test that fails when the rule is removed" does not apply to documentation. A review finding that asks for such a test is answered with this
  decision, not implemented. Corrections are checked by reading against the code; links once at the head with the existing skill `pm-documents:ref-asciidoc`, run
  by the plan during its own work and never wired into the build.
- **Existing tools first, and no open-ended review** (the lesson of PLAN-30, which spent most of 144M tokens and 39 hours on a checker that duplicated a configured skill): before writing
  any code that checks or generates something, the plan compares it with the configured skills and tools, states the overlap and asks the owner. When review rounds on
  one artifact still find new cases after the second round, the plan stops and puts ship, cut or redesign to the owner; it does not take another fix round on its own.
- Build through the canonical commands in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION — the
  question tool names each finding key, the progress record records the selection as `operator-selected: {issue-key}: {reason}`, and the key is
  transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The lane never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every remaining key
  operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head, and a second read of the eight concepts and eight ADRs against the code finds no statement the analysis listed still standing
  (the PR body lists each finding with "corrected", "not confirmed" or "owner decision" and where); one run of `pm-documents:ref-asciidoc` at the head reports no
  broken link (quoted in the PR body; it is not a test).
- The Sonar open-finding read at the head (open new-code issues plus security hotspots to review, and the rules left open) is `0` or every key is
  operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: the ADR-0005 Decision still lists the trailers `Actor-Issuer`, `Auth-Time`, `Auth-Context` and "Releases require step-up by default" (`0005-*.adoc` 32, 35-36) and its
  metadata summary and tag `step-up` (9-10), while ADR-0009 amends the identity part (`0005` 15), re-read at `a8a53a7`.
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 4fc605b: doc/adr/0005 still lists Actor-Issuer, Auth-Time, Auth-Context and the step-up default
- OBSERVED: `YamlWriter` double-quotes every string that is not plain, escaping line breaks (`YamlWriter.java` 42-46), re-read at `a8a53a7`.
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 4fc605b: YamlWriter Javadoc 42 says every other string is double-quoted with line breaks escaped
- OBSERVED: the `pom.xml` comment says "JGit 7.8.0" above the version `7.8.1.202611041320-r` (`pom.xml` 42-46), re-read at `a8a53a7`.
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 4fc605b: pom.xml 42 comment still names JGit 7.8.0 above 7.8.1.202611041320-r; PR 107 added its entry below
- OBSERVED: `InCoreMerger` is used by `DocumentRelease` only among the main sources of `git-store` (`git grep -l InCoreMerger`), re-read at `a8a53a7`.
  - verdict: corroborated | checked_at: 4fc605b75438ca92249b5376cda12870634b707b | by: libraries-initial-implementation/cleanup | rescoped: n/a | evidence: re-read at 4fc605b: git grep -l InCoreMerger over src/main lists InCoreMerger.java and git-store DocumentRelease.java only
- HYPOTHESIS: the remaining findings of the analysis (the concept and ADR items above not marked as re-read) hold as the leaves reported them; the plan re-reads each.

## Expected Surface

- OBSERVED: `doc/concepts/`
- OBSERVED: `doc/adr/`
- OBSERVED: `doc/requirements/` (citations, status text and `NOTE:`s of the left-for-later items; a requirement bullet changes only on the owner's word)
- OBSERVED: `doc/clients/pm-mcp-core.adoc`
- OBSERVED: `pom.xml` (one comment)
- HYPOTHESIS: `doc/README.adoc` (concept and ADR summaries if a title or status changes)

## Dependencies and Sequencing

- Depends on: PLAN-30 (**shipped, PR #104 `bd259b2`, `landings/PLAN-30.md`**: the links of the concepts and ADRs changed there; the requirements are in `doc/requirements/`) and through it PLAN-27 and PLAN-16.
- Overlaps with: PLAN-34 only on `doc/README.adoc`; disjoint from it by directory.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-initial-implementation/plans/PLAN-33-docs-currency.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
