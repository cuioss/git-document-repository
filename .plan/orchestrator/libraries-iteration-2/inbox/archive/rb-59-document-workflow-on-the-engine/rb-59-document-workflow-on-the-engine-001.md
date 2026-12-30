envelope_version=1
sender_type=plan
sender_id=rb-59-document-workflow-on-the-engine
epic=libraries-iteration-2
kind=landing
created=2026-12-30T18:28:40Z

```landing-facts
schema=landing-facts/1
plan_id=rb-59-document-workflow-on-the-engine
epic=libraries-iteration-2
pr=#307
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# Landing: PLAN-59, document workflows on the engine (ADR-0019, step 2)

## Deliverables

All six are met. The plan landed in two pull requests, because the change is 143 files and a reviewer takes 100.

- #302, merged as `6267af63`: the code, the tests and `doc/module-reference.adoc` (127 files). D1 the dependency
  `workflow-core` in `git-forms` alone, the layering rule and the conformance kit; D2 the dialect of documents and
  the shipped default unit; D3 the status `gdr/status.yaml` and the transition as one `advance` inside the step of
  the save; D4 stages and deadlines in a YAML file of their own (`StageSet`, `Kind.stages`); D5 every reader of the
  state reads the status; D6 one answer for a state the unit does not have.
- #307, merged as `978046c2`: the documents of D6 (requirements, designs, guides, ADR-0008, ADR-0016, ADR-0019, the
  concepts, two diagrams), one sentence of the module reference and one test constant (18 files).
- #303 and #304: two slices of #302 opened for the review only and closed unmerged (the operator's choice, see
  Questions asked).

Engine build tested with: `workflow-core-0.1.0-20261227.212551-32`, `cui-workflow` at `8822cc0`.

The run started with the executor at 0.1.2351 and the lane at 0.1.2358 and ended with both at 0.1.2369.

## Hypotheses

- (a) The default workflow passes the verifier as a unit with unchanged behaviour: confirmed. The text is
  `DocumentUnits.DEFAULT_TEXT` (`git-forms/src/main/java/de/cuioss/git/document/forms/DocumentUnits.java:125`), and
  `DocumentDialectTest` runs it through the conformance kit.
- (b) Every key of the workflow file can be said as a clause, `reopen-on-save` included: confirmed, the clause table
  of `DocumentDialect.java:110`. The library adds the transition `gdr-reopen` to the unit it runs
  (`DocumentUnits.java:113`).
- (c) The engine adds nothing to register for a native image: confirmed by reading. `workflow-core/src/main` holds
  no resource and uses no reflection, service loader or resource bundle, and its jar has no `native-image` entry.

## Findings

- The engine lacks, and `git-forms` works within it: an act id is lower case without a dot; the lexer has a fixed
  alphabet and `#` starts a comment; `start` is mandatory; a state no transition reaches is refused; `normalise`
  does not compare the version a status names, so a state the unit has stays whatever the version.
- The store compares an expected blob id only at a path the draft changed. With the state in a file of its own a
  transition no longer changes `document.yaml`, so the comparison was lost until the review found it (major). The
  step now compares it itself (`ExpectedDocument`).
- Sonar `java:S6539` counts only the classes of the same module. `TransitionStep` stood at the limit of 20 on
  `main`, so every class the change gave the step had to be paid for with one taken away.
- `build / sonar-build` is skipped for a pull request that changes documents only: `read_open_issues` then answers
  `undecidable` for good. #307 got an analysis only because a review fix changed a test.
- `CloneReader.changesContent` counts the status (`DocumentLayout.recorded`), the comparison with a reviewed commit
  does not (`DocumentLayout.content`). The design said the opposite for the first; corrected in #307.

## Decisions taken without asking

- Dialect: the clause keywords mirror the keys of the workflow file; one action `doc.perform` with the outcome
  `performed`; the library adds `gdr-reopen` for `reopen-on-save`; main classes (`ListDocuments`, `VerifyOutput`,
  `VerifyFourEyes`) read a unit in the standard dialect, without clauses of an application.
- Status: format, the bound of 4096 bytes, lenient readers and a strict step; a stage operation writes the status it
  read; the engine's disregard of the status version is followed.
- Refusal details of a unit read `<resource>:<line>:<column>: <rule>`.
- `Kind.stages` and the key `stages` of `kinds.yaml`; `VerifyOutput` takes a seventh argument `<workflow-file>`.
- Save: a caller with a draft goes through the draft, every other transition through `StoreWriter.saveFromStep`
  with a watch for a draft that arrives meanwhile; that path always fetches first.
- The expected blob id of `document.yaml` is compared by the step for a transition that moves the state, which is
  when the draft changed that file on `main`.
- The deadline walk reads the history of the directory of a document; a document without a status is in the
  initial state since the first commit of its file, as a file without a state was on `main`.
- `DocumentDialect.NOTIFY` renamed to `NOTIFIED` for a Sonar finding.
- A rewrite of line breaks alone by the gate (`87cb2b2d`, `b07dc2ee`) was committed without a second local build.
- Commits no reviewer saw: on #302 `5d9505b6`, `86fdff99`, `b07dc2ee`, `7aaca17b` (four checks of the step moved
  to the guards of its call, a text block, one test); on #307 `ee79db81` (the fixes of its review).
- #302 was merged with the review gate run without a required reviewer, after its two slices were reviewed.
- Tests and documents were written by forks of this session; the documents of part 2 were compared with the merged
  code by a fresh agent before the pull request opened (nine findings, eight fixed).
- A finding that asked to derive the listings of the documents from the sources was answered with the owner's rule
  that no build step reads a document; the reviewer withdrew it.

## Questions asked

- The size: CodeRabbit skipped #302 (126 files then). The operator chose "Review in two slices": #303 and #304,
  never merged, with the fixes on #302.

## Residue

- A status that is a symbolic link reads as absent for the index contributor and for the history of the inbox:
  contributors are given regular files only (`git-store`). A follow-up in `git-store` would pass presence and mode.
- A historical status above the 16 MiB bound of the clone reader ends a deadline evaluation as `FAILED` instead of
  being passed over as unreadable; a bounded read per kind of file is a follow-up.
- Sourcery refused #302 by its size (optional reviewer).
- Review-body findings, my own count: one on #303 (a status that is a symbolic link, answered), none on #304, one
  on #307 (fixed). `review-gate` reported 0 for #302, which had no review of its own, and 1 for #307.
- Runbook: it has no rule for a second part that is documents only, where Sonar never analyses; it does not say
  that the slices of a refused pull request can be reviewed without merging them; and S6539's way of counting is
  not in `references/sonar-rules.md`.
