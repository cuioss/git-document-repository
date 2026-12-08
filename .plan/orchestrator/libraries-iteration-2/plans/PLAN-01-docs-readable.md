# PLAN-01: Readable documentation — fewer words, no filler, diagrams

epic: libraries-iteration-2
workstream: WS-01

> Staged plan spec. **Executed by Claude Code directly in one session — not through `/plan-marshall`, not as a
> runbook** (the operator's word of 2026-12-07). This spec is the complete brief: the session reads it top to bottom and
> follows it. Nothing outside it is needed except the files it names.

## Objective

The documentation is correct but hard to read. The owner (2026-12-07): "There are nonsensical fill words (like nearly
everywhere using 'reactor' — why?). In addition there are large blocks with text-walls barely readable. The goal is to
provide more sensible information with less words. Introduce a number of diagrams."

Measured at `5a1ec57`:
- "reactor" appears in 13 tracked documents (`git-core/doc/design.adoc` 17×, `doc/requirements/general.adoc` 12×,
  `git-testing/doc/design.adoc` 11×, `doc/concepts/module-structure.adoc` 8×, `git-core/README.adoc` 6×, ...). It is
  Maven jargon for "the multi-module build"; a reader means "all modules" or "the project".
- Paragraphs without a break, list or heading run to 81 lines (`doc/README.adoc`), 80 (`git-forms/doc/design.adoc`),
  55 (`git-store/doc/design.adoc`), 51 (`git-directory/doc/design.adoc`), 49 (`doc/requirements/general.adoc`),
  42 (`git-timestamp/doc/design.adoc`). The "Current state" paragraph of `AGENTS.md` (line 37) is ~120 lines.
- 13,667 lines of AsciiDoc; the three big design documents are 1,314 to 1,557 lines each.
- Re-measured at `a6d44c3` (cleanup, 2026-12-08): "reactor" in 25 tracked documents (the top five unchanged),
  14,281 lines of AsciiDoc, the three big design documents 1,365 to 1,785 lines; the longest paragraphs unchanged
  within three lines. The plan measures its own baseline at its start.
- Six diagrams exist, all under `doc/resources/diagrams/` and all in concept documents; no module README and no
  module guide has one.

Result: every document says the same facts in fewer words, in short paragraphs, lists and tables, with a diagram
wherever it explains a structure, a flow or a lifecycle. Meaning does not change: this plan rewrites wording, not
behaviour or requirements (with the two owner-decided exceptions in deliverable 3).

## Skills to load (Claude Code: invoke each with the Skill tool before writing)

| Skill | Use it for |
|---|---|
| `pm-documents:ref-documentation` | Content quality and tone rules; its `review-content` workflow on every rewritten file. |
| `pm-documents:ref-narrative-styles` | Pick one style per document: `engineering-narrative` for concepts and ADR context, `reference-spec` for requirements, design sections and outcome tables, `tutorial-walkthrough` for `usage.adoc` tasks. |
| `pm-documents:ref-asciidoc` | AsciiDoc format rules; its `validate-format` and link verification over every changed file at the end. |
| `pm-documents:ref-svg-diagrams` | Every new diagram: read `standards/visual-language.md` first, pick the type standard (block, graph, flow, stack, sequence, state, deployment), copy the matching template, verify the render (its Step 4 is mandatory), embed per `standards/asciidoc-embedding.md`. |
| `pm-documents:ref-ascii-diagrams` | Only where a diagram must live in a code comment or plain text (not in AsciiDoc). |

Load `plan-marshall:persona-documenter` first as the working identity.

## Writing rules (apply to every file this plan touches)

1. **No filler.** Remove or replace:
   - "reactor" → "all modules", "the project" or "the build"; keep it only where Maven's reactor mechanics are the
     subject (the enforcer rule `module-layering`, `-pl ... -am`), and there write "the Maven build" once and explain it.
   - Throat-clearing and hedges: "note that", "deliberately", "plain", "as such", "in turn", "whole", "itself" (when
     redundant), "the one ... of", chains of "which ... which".
   - Parenthesis chains: more than one parenthesis per sentence becomes a list or a second sentence.
   - The same fact in several places: state it once where it belongs (requirement → design → guide, see
     `AGENTS.md` § Documentation) and link to it everywhere else.
2. **Short units.** A sentence ≤ 25 words. A paragraph ≤ 5 lines (the target; 8 lines is the hard limit the PR
   reports; the style section of `doc/README.adoc` states both, decided (owner, 2026-12-08, Q2)). Three or more parallel items → a list. Items with
   two or more attributes each (outcome + meaning, key + type + default) → a table.
3. **Lead with the point.** Every section opens with one sentence that says what the reader gets from it.
4. **Diagram first** where a structure, a flow or a lifecycle is explained; the text then explains only what the
   picture cannot.
5. **Keep facts, drop nothing true.** Every fact the old text states is either kept (shorter), moved to the one place
   it belongs, or removed because it duplicates a fact kept elsewhere. Never invent a fact; check each against the code.
6. **Keep anchors and ids.** `[#GDR-X-n]` anchors, requirement ids and the files' paths stay; Audit-Notary links into
   concepts, requirements and module design documents (`AGENTS.md` § Project), so their addresses must not change.

## Deliverables

1. **Rules and `AGENTS.md`.** Write the writing rules above as a short section of `doc/README.adoc` (a style guide for
   later authors, ≤ 20 lines). Rewrite `AGENTS.md`: split "Current state" into one short paragraph per module under its
   own sub-heading (the first epic's HO-18), each ≤ 12 lines, naming the entry types and linking to the module's
   `README.adoc` for the rest; the remaining sections tightened by the rules. The `git-store` paragraph names the classes
   PLAN-35 added (`CommitParsing`, `StoreEvents.Emission`; first epic's `landings/PLAN-35.md`, routed by its HO-22).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-narrative-styles, pm-documents:ref-asciidoc
   - Persona: documenter
2. **Index, concepts and ADRs.** `README.adoc`, `doc/README.adoc` (the 81-line paragraph first), the eight
   `doc/concepts/*.adoc`, the nine `doc/adr/*.adoc` (context and consequences only; an ADR's decision text keeps its
   meaning), `doc/clients/pm-mcp-core.adoc`. Re-check the six existing diagrams against the code and fix what drifted.
   New diagram: the module structure with the two planned messaging modules shown as planned (dashed), in
   `module-structure.adoc`.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-narrative-styles, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
3. **Requirements.** `doc/requirements/*.adoc` in `reference-spec` style. Two content changes the owner decided in the
   first epic: GDR-NFR-4 reworded (HO-14: "every module except `git-testing` must ship the reflection and resource
   metadata it needs in `META-INF/native-image`; whether it works in a native image is verified by the consumer that
   builds one"), and the "met in part" notes that stay true. Any other change of a requirement's meaning is NOT made:
   list it in the PR body as a question for the owner.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-narrative-styles, pm-documents:ref-asciidoc
   - Persona: documenter
4. **`git-core` and `git-testing`.** `README.adoc`, `doc/design.adoc` (the reactor-wide design is the main "reactor"
   source), `doc/usage.adoc`, `doc/extending.adoc`. Diagrams: in-core write with compare-and-swap (sequence); the three
   `git-testing` fixtures and what each provides (block). JGit citations: every "7.8.0" in these modules' documents and
   code comments becomes the version actually checked (7.8.1, `pom.xml` 42), each re-checked against JGit 7.8.1.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
5. **`git-store` and `git-timestamp`.** Same four files each. Diagrams: the reference layout of a store repository
   (`main`, working and collection branches, drafts, release tags, checkpoints, `refs/notes/anchors/*`,
   `refs/anchoring/*`) (block); the anchoring cycle (flow); obtain and verify a timestamp token (sequence). JGit
   citations as in deliverable 4.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter
6. **`git-forms` and `git-directory`.** Same four files each. Diagrams: a transition run (sequence) in the `git-forms` README; the stage lifecycle (state). The diagram of
   a document's directory is drawn by PLAN-11 for the revised layout, not here (decided (owner, 2026-12-08)); the sentence
   why the directory is named by the ULID stays (`DocumentLayout` Javadoc is the source). In `git-directory`: the repository layout (`catalog/`, `persons/`, `erasures.yaml`) and the person
   entry (block); the first login (flow). JGit citations as in deliverable 4.
   **Pseudonyms (owner, 2026-12-08):** a section "Pseudonyms" in `git-directory/doc/design.adoc` under GDR-DIR-2,
   with a two-sentence summary in the README, explaining how a pseudonym is generated: `p-` and 26 Crockford base32
   characters over 128 bits from one `SecureRandom` (cite crockford.com/base32 as the requirement does); why it is
   never derived from authority or subject, which reach the entry only through the subject hash; its lifecycle (held
   in memory at first login, at most `MAX_HELD_IN_MEMORY`, then written by *create* or dropped by *bind*, which keeps
   the bound entry's pseudonym; drawn directly by `saveUnbound`); and the collision handling (the save refuses
   `ENTRY_EXISTS` when `persons/<pseudonym>.yaml` exists on the tip and does not draw again; an erased pseudonym is not
   checked, stated as accepted at a 2^-128 chance). Sources: `Pseudonyms`, `SubjectHash`, `GitPersonDirectory` and
   GDR-DIR-2/3; text only, no code change.
   In `git-directory/doc/design.adoc`, the Failure-analysis rows `Catalogs.attach` and `GitPersonDirectory.attach` name a
   `finally`; the code rolls back through the try-with-resources `AttachRollback` (PLAN-35 advisory, routed by HO-22).
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter

Six deliverables at the split guard; one plan, because the rules must be applied by one hand across all documents. One PR per deliverable
(decided (owner, 2026-12-08)).

## Carried text findings (fold into the deliverable of the file they name)

Read these entries of the first epic and fix every text item that still holds; an item already fixed is skipped:
- `.plan/archived-orchestrators/libraries-initial-implementation/epic.md` § Open Defects, entries "PLAN-34's layer-3 minors and the
  Done-when gaps" and "PLAN-33's layer-3 findings and the documentation items it left to the owner" (and
  `landings/PLAN-33.md`, `landings/PLAN-34.md` of that epic). Items that need a code change or an owner decision are
  not done here; they are listed in the PR body.

## Standing Constraints

- **No behaviour change, no test.** No main or test code changes except JGit version citations in comments. No test,
  script, build step or CI job that reads a document (owner's decision of 2026-12-04, `AGENTS.md` § Documentation).
- **Check every statement against the code** at the session's base; a claim about JGit names the version checked
  (CLAUDE.md).
- **No open-ended review.** One `review-content` pass per file and one link/format pass at the end. If a second pass on
  one file still finds new problems, stop and ask the owner.
- **Secrets (GDR-NFR-3):** no example holds a token, key, subject, e-mail address or person name.
- **Git workflow of `AGENTS.md`, one PR per deliverable (decided (owner, 2026-12-08)):** deliverable n on branch
  `chore/docs-readable-<n>`, cut from `main` after deliverable n-1's PR merged; checks green, every review comment
  handled; merge each only on the owner's word. Run `python3 .plan/execute-script.py plan-marshall:build-maven:maven
  run --command-args "verify"` before every PR that changes a code comment (deliverables 4 to 6).
- **One PR per deliverable**, merged in order 1 to 6, so the reviewer reads one part at a time; the other plans still
  wait for all six (PLAN-01 runs first and alone).

## Done when

Each item is quoted in the PR body of the deliverable it concerns.

- `verify` passes at the head; `pm-documents:ref-asciidoc` link verification over `doc/`, `README.adoc`, `AGENTS.md`
  and the six modules reports no broken link (quoted in the PR body, not a test).
- "reactor" appears only where Maven's build mechanics are the subject (the PR body lists the remaining lines).
- No paragraph over 8 lines remains (the PR body quotes the measurement: the awk count used above).
- Every module `README.adoc` has at least one diagram (`git-forms`: the transition run; its document directory is
  PLAN-11's).
- `git-directory/doc/design.adoc` explains how a pseudonym is generated (format, random source, not derived from the
  identity, lifecycle, collision handling).
- `AGENTS.md` has one "Current state" paragraph per module, each ≤ 12 lines.
- The PR body lists, per file, the line count before and after.

## Claim Labels

- OBSERVED: the counts in the Objective, measured at `5a1ec57` (`git grep -c -i reactor`, `wc -l`, an awk count of
  consecutive non-empty lines without a list item, heading or block marker).
  - verdict: contradicted | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: yes | evidence: at a6d44c3 reactor is in 25 documents, 14,281 AsciiDoc lines, design documents 1,365 to 1,785; Objective re-measured
- OBSERVED: `DocumentLayout` (`git-forms`) defines `document.yaml`, `narrative/`, `.counter` and `report.adoc` and the
  `<collection>/<ulid>/` directory (its class Javadoc at `5a1ec57`).
  - verdict: corroborated | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: DocumentLayout.java 55-64 DOCUMENT_FILE, NARRATIVE_DIRECTORY, COUNTER_FILE, OUTPUT_FILE
- HYPOTHESIS: the six existing diagrams still match the code (deliverable 2 checks them).
  - verdict: unverifiable | checked_at: a6d44c3 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: six diagrams under doc/resources/diagrams at a6d44c3; matching the code is deliverable 2's own check

## Expected Surface

- OBSERVED: `AGENTS.md`
- OBSERVED: `README.adoc`
- OBSERVED: `doc/`
- OBSERVED: `git-core/README.adoc`
- OBSERVED: `git-core/doc/`
- OBSERVED: `git-testing/README.adoc`
- OBSERVED: `git-testing/doc/`
- OBSERVED: `git-store/README.adoc`
- OBSERVED: `git-store/doc/`
- OBSERVED: `git-forms/README.adoc`
- OBSERVED: `git-forms/doc/`
- OBSERVED: `git-timestamp/README.adoc`
- OBSERVED: `git-timestamp/doc/`
- OBSERVED: `git-directory/README.adoc`
- OBSERVED: `git-directory/doc/`
- HYPOTHESIS: comment lines citing JGit 7.8.0 in `git-*/src/main/java/` and `git-*/src/test/java/`

## Dependencies and Sequencing

- Depends on: none
- Waits for the first epic's PLAN-35-exception-handling to land (it changes the documents' failure sections); it
  landed as PR #118 (d3d2fff).
- Overlaps with: every other plan of this epic on documents; runs first and alone.

## Hand-Off Command

Claude Code prompt (paste into a fresh session at the repository root; NOT a `/plan-marshall` command):

```text
Implement .plan/orchestrator/libraries-iteration-2/plans/PLAN-01-docs-readable.md directly in this session.
Do not use /plan-marshall and do not use a runbook. Load the skills its "Skills to load" table names, apply its
"Writing rules" to every file, work deliverable by deliverable in order, one branch
chore/docs-readable-<n> and one PR per deliverable, each cut from main after the previous PR merged, and stop for my
word before merging each PR. When the last PR is merged, write the landing report (PR numbers, merge commits, what changed per deliverable, open questions for the owner) to .plan/temp/plan-01-landing.md and file it:
python3 .plan/execute-script.py plan-marshall:plan-orchestrator:orchestrator inbox write --slug libraries-iteration-2 \
  --sender-type plan --sender-id PLAN-01 --kind landing --payload-file .plan/temp/plan-01-landing.md
```

## Write-Boundary

The session implementing this spec touches only repository documents and the comment lines named above. It creates
and edits NO file under `.plan/orchestrator/` other than its own inbox message — the orchestrator owns every other
ledger write — and reports its outcome through its PR.
