# PLAN-14: Inspecting documents by hand — name field, kind in the document, listing tool

epic: libraries-iteration-2
workstream: WS-05

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

The owner decided (2026-12-08) that the ULID stays the directory name of a document: it is time-ordered, never
changes and carries no personal data. Name-based directories were reviewed adversarially and dropped (the review is in
`plans/archive/PLAN-12-name-slugs-concept.md` of this epic). What stays open is manual inspection: today the type of a
document shows only as its collection directory, mapped to a kind in `kinds.yaml` of the configuration repository, and
the library has no notion of a document's name — whatever a kind's schema declares lands in `document.yaml`. This plan
makes a repository readable by hand without moving a file.

What someone inspecting by hand should get:

```text
01M9AEYMH0GG18D69B29CM0XD7  2026-12-08 09:15  assessment  in-review  Annual risk assessment
└─ ULID (directory) ─────┘  └─ from ULID ──┘  └─ kind ─┘  └ state ┘  └─ name field ───────┘
```

## Deliverables

1. **The name field of a kind.** A schema marks its name field with the annotation keyword `gdr-title`, like
   `gdr-split`: `"gdr-title": true` on one top-level property of `"type": "string"` of the document part. More than one,
   one elsewhere, or a value that is not a boolean is `MALFORMED` at parse time (also in a schema only a reference
   selects). `FormSchema` exposes the property; the forms `IndexContributor` keeps the name of every document, so the
   UI and tools read it from the index. A kind without the keyword has no name (the keyword is optional per kind, decided (owner, 2026-12-08)).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The kind in the document.** Every save writes the kind id into the reserved block of PLAN-11 deliverable 3 (for
   example `gdr: {kind: assessment, state: in-review}`), so a `document.yaml` names its kind without `kinds.yaml`. A
   read whose recorded kind differs from the kind of the collection is `MALFORMED`, naming no value. The block's form is decided (PLAN-11, owner 2026-12-08).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **Listing tool.** A CI-style main class beside `VerifyOutput` (proposed `ListDocuments`), run against a repository
   with its `kinds.yaml`, printing one line per document or numbered entry: key, creation time in UTC (from the ULID's
   timestamp; a numbered entry prints its running number and the time of its first commit), kind, state and name
   (`-` without a name field). It writes nothing into the repository, keeps no index file and reads every blob bounded,
   as the store does. The name is printed to standard output only, never logged (GDR-NFR-3). Decided (owner, 2026-12-08): the name column is printed only with the explicit flag
   `--names` (default off; the column then shows `-`), and the usage guide says not to use the flag in CI, whose
   output is kept like a log.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging
   - Persona: implementer
4. **Decision and documentation.** ADR-0008 (or its PLAN-11 successor) records: the ULID stays the directory and the
   identity, the reasons from the review (uniqueness across per-document branches, drafts across a rename, reused
   names, names in paths as personal data), and the name field and kind as the answer; GDR-FORMS requirements for the
   name field and the kind; design sections; a usage section "Inspecting a repository by hand" with the `grep` view
   and the listing tool.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter

## Inbound from the descriptor-contracts finding (2026-12-14)

`inbox/data-contracts-ingestion-2026-12-14-001.md` (operator, read at `ea18209`; line numbers there have moved) proposes one contract rule for the descriptors. A lead from a read-only analysis, spot-checked by the orchestrator (the unknown-key divergences in `git-forms`, `git-directory` and `git-store` hold). Not a deliverable of this plan unless the plan has room; the owner decides.

- **D2** (reserve the `gdr-` keyword prefix in schemas: an unknown `gdr-*` keyword is `MALFORMED` at parse, with `gdr-title`) belongs to deliverable 1 if it fits.
- **D3** (a `VerifyConfiguration` main: load `kinds.yaml`, every schema, workflow and template through `Definition.of`, the `directory.catalogs` schemas and catalog files, cross-check `when` and deadline pointers) and **D4** (`--validate`: the schema validator over every stored document of a kind, keys and pointers only) go beside deliverable 3's `ListDocuments`, or into a new inspection plan if this one would pass six.

## Standing Constraints

- **Domain terms (owner, 2026-12-08; PLAN-18 naming ADR, PLAN-22):** a draft is *finalized* into a *version*; where
  this spec says "release" of a document (`release`, `Release`, release tag, `SAVED_NOT_RELEASED`), read finalize
  and version, and use the names PLAN-22 introduced (`finalizeVersion`, `Version`, mechanism `finalize`). "Tag" above
  `git-core` means the tags of WS-07 only.
- **Kept from the review:** commit messages, trailers, log lines and exception messages never carry a document name;
  the creation time comes from the ULID in UTC.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code; a specific type (also wrapping a checked exception) is fine.
- **Owner decisions are asked, not taken:** the question of deliverable 1 is decided (2026-12-08); any other the ledger does
  not settle goes to the owner through the question tool, with a recommendation.
- **Conventions of `AGENTS.md`:** results instead of exceptions for expected outcomes, `CuiLogger` with the module's
  `LogRecord` holder, JUnit 5, `cui-test-generator`, EasyMock (HO-12), Javadoc on every public type and method.
- **No test verifies a document** (owner, 2026-12-04). Design and guides written to the rules of PLAN-01
  (`doc/README.adoc` style section). `AGENTS.md`: only the `git-forms` paragraph of "Current state".
- No dependency without the owner's approval; do not touch `.github/project.yml`. Build through the canonical commands
  in `CLAUDE.md`.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- A test per deliverable 1 to 3 fails without the change: a second `gdr-title` refused, a mismatched recorded kind
  refused, the listing tool's output for a fixture repository with a per-document and a numbered kind.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one (HO-19). The plan-marshall `quality-gate` command runs plain `verify` and omits the profile (owner 2026-12-13: the profile stays the gate): run `verify -Ppre-commit` explicitly as the last task of the plan, commit what it rewrites and record the run.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: no name field in the library, the kind only in `kinds.yaml`, `gdr-split` as annotation keyword and
  `VerifyOutput` as CI main class — `git-forms/doc/design.adoc` § GDR-FORMS-1, GDR-FORMS-3, GDR-FORMS-4 at `e7dfc32`.
  - verdict: corroborated | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: the diff e5e2b92c..0e1620d9 (PLAN-07 #174 and #167, #171 to #173) touches none of the files this claim names. Earlier evidence: Kind.java:40 has no name field, kinds.yaml KindConfiguration.java:102, gdr-split FormSchema.java:86, VerifyOutput the CI main class
- HYPOTHESIS: PLAN-11 has landed the reserved block in the decided form `gdr: {state, completion}`.
  - verdict: unverifiable | checked_at: 0e1620d9 | by: libraries-iteration-2/cleanup | rescoped: n/a | evidence: re-grounded at 0e1620d9: the diff e5e2b92c..0e1620d9 (PLAN-07 #174 and #167, #171 to #173) touches none of the files this claim names. Earlier evidence: forward claim on PLAN-11's landing; not landed at 491e90ec (no gdr: block in forms or store main code); guaranteed by the dependency on PLAN-11

## Expected Surface

- HYPOTHESIS: `git-forms/src/main/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-forms/src/test/java/de/cuioss/git/document/forms/`
- HYPOTHESIS: `git-forms/doc/`
- HYPOTHESIS: `git-forms/README.adoc`
- HYPOTHESIS: `doc/adr/`
- OBSERVED: `doc/requirements/git-forms.adoc`
- HYPOTHESIS: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-11
- The name kept by the forms `IndexContributor` (deliverable 1) moves into PLAN-20's single library index entry later
  (owner, 2026-12-08); keep it a plain field so that move stays mechanical.

## Hand-Off Command

```text
claude --model claude-fable-5-2 --effort high "/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-14-document-inspection.md effort=high"
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
