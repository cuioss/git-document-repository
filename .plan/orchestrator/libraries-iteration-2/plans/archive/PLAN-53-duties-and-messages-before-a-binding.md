# PLAN-53: One page names every duty, and a request goes to nobody who has not logged in

epic: libraries-iteration-2
workstream: WS-08

> Staged plan spec — one shippable unit of work, ready for the `/land-spec` hand-off. This spec is SELF-SUFFICIENT:
> the emitted command is a one-line pointer and carries no brief. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and hand-off contract.

## Objective

Four medium findings of the quality report: DOCS-2 and DOCS-3 (`doc/quality-report/documentation.adoc`), SEC-C-4
(`doc/quality-report/security-identity.adoc`) and SEC-B-5 (`doc/quality-report/security-integrity.adoc`, its documentation part), with the low
finding DIR-A-5 (`doc/quality-report/git-directory-persons.adoc`), which corrects the same caution as SEC-C-4. Each finding holds its evidence
and its recommendation; read it there first. After this plan an operator and an application developer find every duty the guarantees
rest on in one place, the documents state one rule on the subject of a user in an attestation, and a request to finalize a document does not
go into the inbox of an entry nobody has logged in for.

## Deliverables

1. **The holders of a role are persons who have logged in** (SEC-C-4). `WorkflowTasks.holders` asks the directory for the role alone, so a
   prefilled entry without a login is a recipient, and whoever binds it later reads what was sent before.
   **Question to the owner, before the code:** the holders are the bound entries only, and the effect of a message sent to an unbound entry
   directly is documented (recommended: it is small, and the application still chooses its recipients), or `PersonEntry.Member` also tells
   whether it is bound and `Messaging.send` answers an unbound recipient with an outcome of its own. The second changes a public record of
   `git-store`, every place that creates one and the contract of a foreign `PersonDirectory`; with it, split the plan or tell the
   operator before the work starts.
   With the first answer: a document whose role only unbound entries hold is a task without holders, and becomes a task of the person with
   the first search after the binding. The Javadoc of `find` and of `holders` and GDR-INBOX-6 say so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-security, pm-dev-java:junit-core
   - Persona: implementer
2. **One page of duties** (DOCS-2, SEC-B-5). A page below `doc/`, listed in the documentation index, with the duties of the application and of
   the operator: Git server and repositories, keys and evidence, host and process, personal data, rights and content. The tables in _Duties of
   the Application and the Operator_ of the report are the start, not the text: they were checked at an older commit, and several rows are met,
   changed or fixed since (the protection of the references is now in the guide of `git-store`, `VerifyAnchors` and `VerifyOutput` have new exit
   codes, a clone directory of another account is refused, the rendering of generated output is described). Check every row against the code and
   the documents of this commit, and drop or correct it.
   - Each row names the duty, who has it, what fails without it, and links the one place that describes it. A duty no document describes yet
     is described on the page.
   - The page says what the libraries check of a signature at run time and what they do not, when an application calls
     `SignatureVerification.verify` (after a fetch and before a finalize), and what it does with a finding. Whether a setting refuses a
     finalize over an unverified commit stays an open question of the owner; it is no work here.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
3. **Every guide leads to the page** (DOCS-2). The usage guide of each module links it in its setup, the partial lists in `identity-and-signing.adoc`,
   `data-protection.adoc` and the guide of `git-directory` link it instead of standing alone, and `RefusingFS.systemReader` is a step of the setup and
   not an option, in the guide of `git-core` and in that of `git-store`.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter
4. **One rule on the subject in an attestation, and an honest caution on the binding** (DOCS-3, SEC-C-4, DIR-A-5).
   - **Question to the owner, before the text:** an attestation holds no subject and no other personal data (recommended: GDR-DIR-2 and
     ADR-0005 say so, and a subject in a signed commit undoes every erasure), or the application may record it, and the other documents
     follow. GDR-NFR-3, Open Question 2 of the concept on identity, `data-protection.adoc` and the Javadoc of `Attestation` then say the same.
     The store cannot recognise a subject: it stays a duty and becomes no check.
   - The caution on binding (`doc/concepts/directory-and-catalogs.adoc`) names the second effect, the messages sent before; it no longer says
     that the binding commit carries the pseudonym of the user who bound the entry, and it describes the trace through the subject hash and the
     repair by hand. The guides of `git-directory`, `git-messaging` and `git-messaging-inbox` repeat what concerns them.
   - A `*Fixed:*` line for each of the five findings, that of SEC-B-5 for its documentation part; the answered questions in
     `doc/quality-report/README.adoc`; `AGENTS.md`.
   - Skills: pm-documents:ref-documentation, pm-documents:ref-asciidoc
   - Persona: documenter

## Standing Constraints

- PLAN-51 works in `git-store` with its documents, PLAN-52 in `git-forms` with its documents, both at the same time. In `git-store/doc/usage.adoc`
  and `git-forms/doc/usage.adoc` this plan changes the setup section only (the link, the step). Whoever lands second takes `main` in.
- No production file is changed outside `git-messaging-inbox/`, except Javadoc of `Attestation` when the owner's answer needs it.
- A fact is stated once and linked from elsewhere (`doc/README.adoc`, _Writing Style_). The page of duties repeats no table a guide already
  holds.
- Every statement on what a Git server, a tool or a law does cites the source it was checked against.
- Addresses stay stable: Audit-Notary links into concepts, requirements and module design documents. No anchor there is renamed.
- Left out on purpose, no work here: SEC-B-2, SEC-B-4, SEC-B-8, STORE-B-2, STORE-B-3 and DOCS-4 (each needs a decision or code of
  its own), and the other low findings on the documentation. A row of the page may name the duty that follows from such a finding.
- The behaviour of deliverable 1 starts with a test that asserts the right behaviour and fails before the fix.
- **GDR-NFR-3 is the measure:** a detail names a position, a key or a rule, never a value.
- A question this spec does not settle goes to the owner through the question tool.
- **Owner rule of 2026-12-07 (binding):** no `catch` or `throw` of raw `Throwable`, `Exception`, `RuntimeException` or
  `Error` outside framework code. A test method may declare `throws Exception`; a helper of a test may not.
- **Results, not exceptions** for expected outcomes; `@NullMarked`, Javadoc on every public type and method,
  `DomainTermAbsenceTest`, one `LogRecord` holder per module, license headers through `-Ppre-commit`.
- **No test verifies a document** (owner, 2026-12-04). Documents and Javadoc state the current state only, no history; the quality
  report is a dated record and the one exception.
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
- A test asks for the holders of a role that a bound and an unbound entry hold and reads the owner's answer, through `holders` and through
  `find`; a second one binds the entry and finds the task of the person. The first fails at `98a600a9`. The double of the person directory
  evaluates the binding of the query.
- The pull request lists every row of the report's duty tables with what became of it: taken over, corrected, or dropped with the reason.
- The usage guide of every module links the page of duties, and the documentation index lists it.
- A search over `doc/`, the module documents and the Javadoc finds no statement on the subject in an attestation that contradicts the
  owner's answer; the pull request names the search.
- `verify -Ppre-commit` rewrites no file outside the footprint, or the plan reports each one.
- The Sonar open-finding read at the head is `0` or every key is operator-selected; a failed read is `unknown`, never `0`.

## Claim Labels

- OBSERVED: `WorkflowTasks.holders` asks `PersonQuery.anyMembership` without a binding (`WorkflowTasks.java:178-179`), and `PersonQuery.withBinding` exists (`PersonQuery.java:181`), at `98a600a9`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: WorkflowTasks.java:178-179, PersonQuery.java:181
- OBSERVED: `PersonEntry.Member` has no component that tells whether the entry is bound, and `Dispatch.to` delivers to every member (`Dispatch.java:104-107`), at `98a600a9`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: PersonEntry.java, Dispatch.java:104-107
- OBSERVED: GDR-NFR-3 permits "the subject of its authority" in an attestation (`doc/requirements/general.adoc:317`), and `identity-and-signing.adoc:89-100` leaves identifiers out, at `98a600a9`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: doc/requirements/general.adoc:317, doc/concepts/identity-and-signing.adoc:89-100
- OBSERVED: `git-store/doc/usage.adoc` holds the section _Protect the references on the Git server_, and no page lists the duties of all modules, at `98a600a9`.
  - verdict: corroborated | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: read at origin/main: git-store/doc/usage.adoc, doc/README.adoc
- HYPOTHESIS: every provider of `PersonDirectory` can answer a search for bound entries; the contract names only a search for unbound ones as possibly `NOT_SUPPORTED`. Confirm in the contract before deliverable 1 relies on it.
  - verdict: unverifiable | checked_at: 98a600a9 | by: libraries-iteration-2/next | rescoped: n/a | evidence: PersonDirectory.find names UNBOUND only as an example of NOT_SUPPORTED; the run confirms it before deliverable 1

## Expected Surface

- OBSERVED: `git-messaging-inbox/src/main/java/de/cuioss/git/document/messaging/inbox/`
- OBSERVED: `git-messaging-inbox/src/test/java/de/cuioss/git/document/messaging/inbox/`
- OBSERVED: `git-messaging-inbox/doc/`
- OBSERVED: `git-messaging/doc/`
- OBSERVED: `git-directory/doc/usage.adoc`
- OBSERVED: `git-core/doc/usage.adoc`
- OBSERVED: `git-store/doc/usage.adoc`
- OBSERVED: `git-forms/doc/usage.adoc`
- OBSERVED: `git-timestamp/doc/usage.adoc`
- OBSERVED: `doc/README.adoc`
- OBSERVED: `doc/concepts/directory-and-catalogs.adoc`
- OBSERVED: `doc/concepts/identity-and-signing.adoc`
- OBSERVED: `doc/concepts/data-protection.adoc`
- OBSERVED: `doc/requirements/general.adoc`
- OBSERVED: `doc/requirements/git-messaging-inbox.adoc`
- OBSERVED: `doc/quality-report/README.adoc`
- OBSERVED: `doc/quality-report/documentation.adoc`
- OBSERVED: `doc/quality-report/security-identity.adoc`
- OBSERVED: `doc/quality-report/security-integrity.adoc`
- OBSERVED: `doc/quality-report/git-directory-persons.adoc`
- OBSERVED: `AGENTS.md`

## Dependencies and Sequencing

- Depends on: PLAN-48
- After PLAN-48 (#279 `98a600a9`), which wrote the section on the protection of the references. Beside PLAN-51 it shares `AGENTS.md`,
  `git-store/doc/usage.adoc` and `security-integrity.adoc`; beside PLAN-52 `AGENTS.md`, `git-forms/doc/usage.adoc` and `security-identity.adoc`
  (operator, 2026-12-28: emitted with this overlap).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/libraries-iteration-2/plans/PLAN-53-duties-and-messages-before-a-binding.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under
`.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger
write — and reports its outcome through its PR and its inbox message. The inbox exception's qualifiers and the sole
sanctioned write mechanism are stated in `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger
Write-Boundary.
