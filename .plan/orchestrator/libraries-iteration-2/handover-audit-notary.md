# Workflow features: where each one lives

epic: libraries-iteration-2 — WS-06. Operator, 2026-12-08: "The feature set is defined by the UI, but we need to
decide where something lives sensibly." Source of the feature set: Audit-Notary at `f40fd89` (`web-app`, `web-mock`,
`doc/specification/rest-api.adoc`, `doc/use-cases/02-documents.adoc`, `doc/concepts/staged-documents.adoc`).

**Rule.** Library: what must hold for every writer and be verifiable from the repository alone. Library declares and
calls, application decides: what needs the application's login or rights. Application: presentation and its domain,
expressed as configuration where the library offers a mechanism.

| Feature (UI) | Lives in | Plan / note |
|---|---|---|
| States, transitions, the workflow file | library (`git-forms`), one format both use | PLAN-15 (1) |
| Right per transition and per stage operation | declared in the file, checked by an application callback | PLAN-15 (2) |
| `transitions[]` with reasons for a refused one | library query, application renders | PLAN-15 (3) |
| History kinds (`submit`, `release`, `complete`, ...) | library: `Transition` trailer in every commit | PLAN-15 (4) |
| Step-up before a transition | library calls `IdentityVerifier`; MFA redirect and password prompt stay in the application | exists (GDR-FORMS-7) |
| Released once, then frozen (`DOCUMENT_RELEASED`) | library, at write time | PLAN-16 (1) |
| First save after a release reopens, `v<n+1>` | library workflow option | PLAN-16 (2) |
| Release exactly the reviewed revision (`CHANGED_SINCE_REVIEW`) | library; the application passes the commit id it showed | PLAN-16 (3) |
| Four-eyes / separation of duties | library, opt-in per transition, with a CI check | PLAN-16 (4) |
| Deadline rules (`aware-at + PT72H`, met by a field, `OPEN`/`MISSED`) | library mechanism; rule ids like `gdpr-art33` in the application's configuration | PLAN-16 (5) |
| Stages (complete, reopen, `STAGES_OPEN`, `STAGE_LOCKED`) | library | exists (GDR-FORMS-5); their right: PLAN-15 (2) |
| Withdraw from review, multi-step approval | configuration: more transitions and states, each with its right and four-eyes rule | no code |
| Release request by an agent (UC-DOC-8) | messaging: a message to the holders of the role the workflow names (`notify: <team>/<role>`), with the document link | PLAN-08 (decided 2026-12-08) |
| Assignment of a document or task to a person | deferred; the messaging concept records it as an open question | PLAN-08 (decided 2026-12-08) |
| Due lens (grouping Overdue/Today/..., review items per approver) | application, over the library's `Deadlines` and state queries | Audit-Notary |
| Server-sent events (`document-transitioned`, ...) | application, fed by the library's `CommitListener` | Audit-Notary |
| Risk transfer from a threat (`TRANSFER_PENDING`) | application domain, over typed links | Audit-Notary |
| Periodic threat-model review date from the protection need | configuration: several `review-interval` deadlines with `when` | Audit-Notary config |

## For Audit-Notary (its own orchestrator; not written from here)

- Adopt the converged workflow format of PLAN-15 in every category's `workflow.yaml` once it lands. Names decided
  2026-12-08: transition `id` unique within the workflow, `initial`, `step-up` (also on stage `complete` and
  `reopen`), `mechanism` optional, `notify: <team>/<role>` on a state, own keys under `x-`.
- Replace its own rights check per transition by implementing the library's access callback; keep the rights model.
- Pass the reviewed commit id in the release request (`change-reviewed-revision`); map the library's new outcomes
  (`ACCESS_DENIED`, `DOCUMENT_FROZEN` to its `DOCUMENT_RELEASED`, `CHANGED_SINCE_REVIEW`, `SAME_PERSON`) to its API answers.
- Fix the broken links to `git-document-repository/blob/main/doc/specification/git-forms.adoc` — the file is
  `doc/requirements/git-forms.adoc` (for example `doc/concepts/staged-documents.adoc:69`, `:138`, `:174`, `:196`, `:235`).
- Its open question "whether stages move into the library" (`staged-documents.adoc:256-295`) is answered: they are in
  `git-forms` (GDR-FORMS-5).
- Four-eyes is off by default: enable it per transition with `distinct-from`. Workflow tasks are computed by
  `git-messaging-inbox` from `notify` states; nothing to store.
- The libraries may break their API and stored format until 1.0, without migration (owner, 2026-12-08).
- A state into which a transition finalizes is marked `finalized: true`, not `released` (owner, 2026-12-08, third
  grilling, Q4); the UI may still label the step "release".
- Two repositories per installation by default (Q10 to Q12): `content` (configuration, catalogs, documents) and
  `persons` (person entries, inbox), the latter rotated so erased data leaves the history; more repositories stay
  possible for confidentiality or retention.
- Deadline messages: the library sends none on its own. `git-messaging-inbox` offers `dueNotifications(since,
  until)`; the application's scheduler sends each with its own technical sender and keeps the window since its
  last run (Q15).
- Read access changes before 1.0 (owner, 2026-12-08; PLAN-18 to PLAN-20): `PersonDirectory.holders`,
  `GitPersonDirectory.unbound` and `unconfirmed` become `find(PersonQuery)`; catalogs are listed through
  `Catalogs.find(CatalogQuery)`; `Deadlines.Entry` and `Stages.Entry` give way to one library index entry for documents
  searched with `find(DocumentQuery)`. Tags (entries of tag catalogs, for example a company) can be set on persons and
  on document fields of format `gdr-tag` and searched; adopt them where the application filters today.
- Tags and every catalog entry carry optional display attributes `description`, `color` (`#rrggbb`) and `icon` (a name
  the application maps to its own icon set); the UI decides how to show them (owner, 2026-12-08; PLAN-18, PLAN-19).
- Domain terms above `git-core` (owner, 2026-12-08: "version, finalize from draft"; PLAN-22): a draft is *finalized*
  into a *version*; "release" disappears from the library API (`StoreWriter.release` becomes `finalizeVersion`,
  `Release` becomes `Version`, the `kinds.yaml` mechanism `release` becomes `finalize`, `SAVED_NOT_RELEASED` becomes
  `SAVED_NOT_FINALIZED`). The application names its own process steps: a transition may be called `publish` and bind
  to the mechanism `finalize`. Nothing has been released or used, so there is nothing to migrate.
