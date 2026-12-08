# PLAN-12: Name-based document paths — concept, decisions, requirements

epic: libraries-iteration-2
workstream: WS-05

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The operator (2026-12-08): "Create name slugs (based on the document name, a universal pattern for maximum
compatibility). Automatically resolve a name conflict using a yyyy-mm-dd suffix; on collision number it. If there is no
document name, number the document types. If the name or type changes, adapt the stored name (git mv) complying to the
naming rules above. Rationale: ULIDs are not easy to navigate." The operator asked for an adversarial review, naming
conflicts from different users on the same name or type as the hard part.

This plan writes the concept, the decision and the requirements, and settles every open question below with the owner.
No code: PLAN-13 implements.

## Ground truth (OBSERVED at `e7dfc32`)

The ULID is the key everywhere today: the directory `<collection>/<ulid>/`, the working branch
`refs/heads/<collection>/<ulid>`, the never-moved release tags `refs/tags/<collection>/<ulid>/v<n>`, the drafts
`refs/drafts/<pseudonym>/<collection>/<ulid>`, the typed links `<alias>:<kind>/<ulid>`, the index, and `DocumentPaths`,
which derives the paths of a document from its id. A per-document document lives on its own working branch until
it is released into `main`; a save is a compare-and-swap on that branch only.

## Adversarial review (operator-requested, 2026-12-08)

Each finding with the proposed answer; the answers marked **owner** are put to the owner.

1. **Identity versus location.** If the slug became the key, every rename would move the branch, the drafts and the
   links, and the never-moved release tags would keep the old name. *Proposal:* the ULID stays the identity in every
   reference, link, tag, message link (PLAN-08) and commit message; the slug is only the directory. Consequence: the
   path is no longer derivable from the id — `DocumentPaths` needs the mapping (the ULID recorded in the document under
   the reserved key of PLAN-11 deliverable 3, read by the index).
2. **No single place to check uniqueness.** Two users create "Annual report" at the same time: each document is on
   its own working branch, each save swaps only that branch, both see `annual-report` free, both get it. The collision
   surfaces at release (merge into `main`) or never, if one stays unreleased. *Proposal:* a per-collection name
   reservation on one shared reference, taken by compare-and-swap before the create or rename is saved (the same
   mechanism as the numbered collection's counter). A reservation whose save then fails is released, or expires like a
   draft. Cost: one extra push per create and rename.
3. **Draft against a rename.** User A holds an unsaved draft under `annual-report/`; user B renames the document to
   `annual-report-2025/`. Re-applying A's draft onto the tip would revive the old directory beside the new one or lose
   A's edits. *Proposal:* drafts and the three-way merge (`StateMerge`, `DraftStaging`) work on paths relative to the
   document root and are mapped onto the tip's current directory on every attempt.
4. **Concurrent renames.** A renames to X, B to Y: the lease decides; the loser's retry recomputes from the tip and
   re-reserves. Two documents renamed to the same name: the reservation decides.
5. **Which date.** The date of the collision is not reproducible: a retry across midnight or in another time zone gives
   another slug. *Proposal:* the document's creation date, read from its ULID's timestamp, in UTC — the same on every
   retry. The bare name goes to whoever reserves it first, not to whoever was created first.
6. **Names that look like suffixes.** "Report 2026-12-08" and "Risk 3" give slugs equal to a suffixed or type-numbered
   slug. Safe only if uniqueness is always checked against the set of taken slugs and a slug is never parsed back for
   meaning. *Proposal:* state that rule.
7. **No name: numbering by type.** Needs a counter per type, swapped like `.counter`; a document that gets a name later
   is renamed, so the numbers have gaps. **Owner:** what is "type" — the kind (collection) or a field? A change of
   kind is a different collection, branch, schema and workflow: a migration, not a move. *Proposal:* type change out of
   scope; the number uses the kind's name.
8. **Reused slugs.** After a rename, `annual-report` is free; a new document takes it; old bookmarks, paths in history
   and the paths in release tags now lead to a different document. **Owner:** retired slugs stay reserved (proposal) or
   become free.
9. **The pattern.** Lowercase `a-z`, `0-9` and `-`; no leading, trailing or double `-`; German transliteration
   (`ä`→`ae`, `ö`→`oe`, `ü`→`ue`, `ß`→`ss`), then Unicode NFKD with the marks dropped; a name with nothing left (only
   CJK, emoji, punctuation) falls back to type numbering; at most 60 characters before the suffix, cut at a `-`; the
   Windows device names (`con`, `prn`, `aux`, `nul`, `com1`–`com9`, `lpt1`–`lpt9`) get a suffix. ASCII lowercase avoids
   case-insensitive file systems and NFC/NFD differences (macOS). **Owner:** transliteration German or neutral, and the
   length.
10. **Personal data in paths.** A document named after a person ("Incident Max Mustermann") puts the name into a tree
    path of every later commit and into the rename history. Erasing the name in `document.yaml` does not remove it
    from past paths; today the ULID path carries nothing (`doc/concepts/data-protection.adoc`, GDR-NFR-3). **Owner:**
    accept and document, or a kind setting `paths: slug | ulid` (proposal: slug by default, `ulid` for kinds that hold
    personal data). The persons' collection of `git-directory` stays pseudonymous in any case.
11. **Renames on every save.** Each name edit moves the whole directory; Git records delete and add, so a history by
    path breaks at each rename. *Proposal:* the path follows the name on `save` and `release`, never on an intermediate
    save; history and diffs go by ULID, not by path. **Owner:** on every save, or only at release.
12. **Numbered kinds.** Entries already carry a readable running number (`R-042`). *Proposal:* slugs for per-document
    kinds only.
13. **The same document twice.** Two users create the same real-world document under the same name: the suffix hides
    the duplicate. *Proposal:* the create result reports that the bare name was taken and by which document (ULID), so
    the UI can offer to open it; the library still creates.
14. **Alternative without reservation (for the owner's comparison).** `<slug>~<last 8 chars of the ULID>`, lower
    case (`01M9AEYMH0GG18D69B29CM0XD7` → `annual-report~29cm0xd7`): the
    suffix is taken from the 80 random bits, never from the leading 10 characters, which are the timestamp (the first 8
    alone are identical for every document created within the same 256 ms). 40 random bits make a clash within one
    collection negligible but not impossible, so a save still checks the taken set and lengthens the suffix on a clash.
    Unique without a shared reference (removes 2, 5, 6, 8), still readable; keeps 3, 10, 11. **Owner:** the rule as given with the reservation (proposal, as the operator asked) or this form.

## Deliverables

1. **Concept** `doc/concepts/document-paths.adoc` (engineering-narrative style): identity versus location, the slug
   rule, the reservation, rename and drafts, the date and number suffixes, data protection; diagrams: the reservation
   and save sequence, the rename against a concurrent draft.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-narrative-styles, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
2. **Decision.** An ADR (next free number) recording the owner's answers to the questions above, superseding the
   ULID directory of ADR-0008 (or of its PLAN-11 successor).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
3. **Requirements.** New "must" statements in `doc/requirements/git-forms.adoc` (slug, suffixes, rename) and
   `doc/requirements/git-store.adoc` (reservation, path mapping), next free numbers; `data-protection.adoc` extended by
   finding 10.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- **Owner decisions are asked, not taken:** every finding marked **owner** is put to the owner through the question
  tool, one at a time, with the proposal as recommendation; the answers go into the ADR.
- Every statement about an external product or standard (Unicode NFKD, Windows reserved names, Git rename detection)
  cites the source it was checked against.
- Written to the rules of PLAN-01 (`doc/README.adoc` style section). No test verifies a document (owner, 2026-12-04).
- Do not touch `.github/project.yml`.

## Done when

- Every **owner** question above is answered and recorded in the ADR; every finding is answered in the concept.
- The requirements cite the ADR and number without gaps.

## Claim Labels

- OBSERVED: the reference layout and `DocumentPaths` in `git-store/doc/design.adoc`, the layout in
  `git-forms/doc/design.adoc` § GDR-FORMS-3, both at `e7dfc32`.
- HYPOTHESIS: the reservation can reuse the compare-and-swap of `ReferenceUpdater` as the counter does.

## Expected Surface

- HYPOTHESIS: `doc/concepts/document-paths.adoc`
- HYPOTHESIS: `doc/adr/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- OBSERVED: `doc/requirements/git-store.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- HYPOTHESIS: `doc/resources/diagrams/`
- OBSERVED: `doc/README.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-01
- Documents only; may run beside a container plan. Overlaps PLAN-11 on ADR-0008 and `doc/requirements/git-forms.adoc`:
  not together with PLAN-11.

## Hand-Off Command

```text
/plan-marshall task="implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-12-name-slugs-concept.md"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
