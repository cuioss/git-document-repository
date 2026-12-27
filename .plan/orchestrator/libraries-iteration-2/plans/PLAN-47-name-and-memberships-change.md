# PLAN-47: The name and the memberships of a bound entry can change

epic: libraries-iteration-2
workstream: WS-06

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

A person who changes the team, the role or the name keeps the pseudonym and changes the own entry, through the person directory. Today
GDR-DIR-2 fixes both for a bound entry, and only two ways of an operator exist: erase and prefill, which gives a new pseudonym, or a
commit outside the libraries. The owner decided on 2026-12-26 that a user may change the own name and memberships after the first login;
the requirement came from Audit Notary (#264, `inbox/archive/`, sender `audit-notary-configurable-content-implementation`).

## What Audit Notary needs

- An attested write by that person or an administrator, at any time, as for the contacts and the tags. The pseudonym, the subject hash and
  `since` stay.
- At least one membership stays; each team and role is checked as in a first login.
- A saved change counts as a confirmation, or can be written with one in one commit. Its request `PUT /api/v1/directory/me` saves name,
  memberships and tags together and answers the date of the confirmation.
- Nothing waits for it today.

## Deliverables

1. **The write.** `GitPersonDirectory` gets one attested write that sets the name and the memberships of a bound entry in one commit on
   `main` and keeps every other line of the file, with the checks `create` and `bind` apply to both and the rules every attested write
   has: the author names a bound entry, before the save and on the tip of every attempt; an unbound or missing entry, an entry that cannot
   be edited and one above the size limit are refused as by `saveTags`; a write that changes nothing makes no commit. No detail, log line
   or commit message carries a name or a membership.
   **Questions to the owner, before the code, with these recommendations:** (a) one new call that also takes the tags, optionally, so one
   request is one commit; (b) it sets `confirmed` when the author is the person of the entry, and leaves it when an administrator writes;
   (c) a concurrent change answers as `saveTags` does: the given values are written onto the entry of the tip; (d) whether the initials
   stay when the name changes (recommended: they stay, `saveInitials` changes them).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **What follows from a changed membership.** Read and test what the rest answers after the change, and change nothing that is right: the
   person search and the holders of a role answer the new membership and no longer the old one; the tasks of a role and the recipients of
   a request to finalize follow; an erasure records the memberships the entry held last; a rule on two different persons compares
   pseudonyms and is not affected; a document that names the pseudonym shows the memberships of today. What is wrong is fixed in
   `git-directory`; a needed change of another module is a question to the owner.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
3. **What PLAN-44 left in the same package** (#266, `landings/PLAN-44.md` m1 to m3). (a) `SubjectHashText.opensBlockText` copies the rest of a
   line for every anchor or tag in it (`SubjectHashText.java:187-193`), so a file of nearly 1 MiB with one line of `&` and blanks holds a
   refresh for a time that grows with the square of its length: the search is linear, shown by allocated bytes as in
   `DirectoryYamlTest`. (b) `CatalogEntryTagsTest#shouldRefuseInvalidTag`, case "malformed: a mapping", looks for the absence of `gip`,
   which a generated repository name can contain, and failed a build: it takes a planted value of `GitGenerators.distinctTexts()`, as
   other cases do. (c) Text: the initials of an entry that does not read count as free, so a repair can leave two holders
   (`git-directory/doc/design.adoc:1864` says that only a hand-written file can); the `*Fixed:*` line of DIR-A-1 says what is left: the
   person of a file whose hash cannot be found can create a second entry.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Documents.** GDR-DIR-2, GDR-DIR-5 and GDR-DIR-7 with their design sections; the section _A confirmation cannot change a team_ of
   `git-directory/doc/usage.adoc`, _Staying Current_ of `doc/concepts/directory-and-catalogs.adoc` and the sentence of
   `doc/resources/diagrams/person-entry-structure.svg` that repeat the old rule; the Javadoc and `AGENTS.md`. The section anchors other
   documents link to stay or every link follows; Audit Notary links to requirements, concepts and design documents. Left by PLAN-35 (#262,
   `landings/PLAN-35.md` m6): the usage guide of `git-directory` says that the limit of 4,096 characters for a text matched against a
   `pattern` holds for an application catalog entry too.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc, pm-documents:ref-svg-diagrams
   - Persona: documenter

## Standing Constraints

- What PLAN-41 (#259) and PLAN-44 (#266) guarantee stays: no write is authored by an erased pseudonym, and an entry that cannot be read is no
  missing entry: the new write of an entry that does not read is `MALFORMED` (`ENTRY_UNREADABLE_DETAIL`), as every other one.
- No right derives from a membership in the libraries; who may call the write for whom is the application's decision, as for the other
  writes of the directory.
- Each behaviour starts with a test that fails before the change.
- No source or test below `git-core/`, `git-store/`, `git-forms/`, `git-timestamp/`, `git-messaging/` or `git-messaging-inbox/` is changed
  without the owner's word.
- Every read of a commit, tree or blob goes through `RepositoryReader` of `git-core`.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history.
- Breaking changes are allowed before 1.0, without migration (owner, 2026-12-08).
- **Never touch `.github/project.yml`.** No dependency without the owner's approval. Build through the canonical commands in
  `CLAUDE.md`; run `verify -Ppre-commit` as the last task, commit what it rewrites and record the run.
- Reviews and the merge follow the runbook `/land-spec` and `AGENTS.md`, _Git Workflow_ 6: the review gate must allow the merge of the
  very head that is enqueued.
- Sonar is configured for this project: an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE
  OPERATOR'S SELECTION — the question tool names each finding key, the progress record records the selection as
  `operator-selected: {issue-key}: {reason}`, and the key is transmitted through
  `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
  The run never records a dismissal of its own. The merge gate reads the open-finding count at the head — `0`, or every
  remaining key operator-selected; an `undecidable` read blocks.

## Done when

- `verify` passes at the plan's head on the CI matrix (Java 25, 27).
- Tests change name and memberships as the person and as an administrator: one commit, the same pseudonym, subject hash, `since`, contacts,
  initials and image, `confirmed` by the owner's answer.
- Tests refuse: no membership, a blank name or membership, an unbound and a missing entry, an author without a bound entry, also when that
  entry is erased between the check and the attempt; nothing is written.
- A test searches the holders of the old and of the new role after the change, on the writing instance and on one that fetched it.
- A test erases the entry afterwards: the former member carries the new memberships.
- A test shows that the search for the subject hash in a line of anchors allocates in proportion to its length; it fails at `1910dc2e`.
- `CatalogEntryTagsTest` looks for no value a generated name can contain.
- No document of the repository says any more that the name or the memberships of a bound entry stay fixed.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: GDR-DIR-2 says "The name and memberships of a bound entry must stay fixed." (`doc/requirements/git-directory.adoc:36`), at `458e3c72`.
  - verdict: corroborated | checked_at: aab95b36 | by: libraries-iteration-2/next | rescoped: n/a | evidence: re-read: git-directory.adoc:36
- OBSERVED: no public write of `GitPersonDirectory` changes the name or the memberships of a bound entry (`saveContacts` :2512, `saveTags` :2613, `saveInitials` :2715, `saveImage` :2832, `confirm` :2290-2349; `save` :2106 is for unbound entries), at `458e3c72`.
  - verdict: corroborated | checked_at: aab95b36 | by: libraries-iteration-2/next | rescoped: n/a | evidence: re-read after #266: no public write of GitPersonDirectory added; lines moved (saveContacts :2627, saveTags :2730, saveInitials :2834, saveImage :2953, confirm :2403-2462, save :2197)
- HYPOTHESIS: `git-messaging-inbox` and `git-forms` follow a changed membership without a change of their own, since they ask the directory on every call; deliverable 2 shows it.
  - verdict: unverifiable | checked_at: aab95b36 | by: libraries-iteration-2/next | rescoped: n/a | evidence: deliverable 2 shows it by tests

## Expected Surface

- OBSERVED: `git-directory/src/main/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/src/test/java/de/cuioss/git/document/directory/`
- OBSERVED: `git-directory/doc/`
- OBSERVED: `git-directory/README.adoc`
- OBSERVED: `doc/requirements/git-directory.adoc`
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc`
- OBSERVED: `doc/resources/diagrams/person-entry-structure.svg`
- OBSERVED: `doc/quality-report/git-directory-persons.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-44
- After PLAN-44 (the same package of `git-directory`; operator, 2026-12-27), which landed with #266 `1910dc2e`; read again at `aab95b36`.
  Beside PLAN-45 and PLAN-46 it shares `AGENTS.md` alone.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-47-name-and-memberships-change.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
