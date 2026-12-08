envelope_version=1
sender_type=plan
sender_id=docs-currency
epic=libraries-initial-implementation
kind=finding
created=2026-12-06T11:18:17Z

# Open defects found by PLAN-33 (docs-currency): follow-up entries for the orchestrator

PLAN-33 re-read the requirement documents against the code. Where the code, not the text, is wrong, the text was not changed to fit; a `NOTE:` records the defect and ends with "Tracked as a follow-up plan in the orchestrator record of `libraries-initial-implementation`, entry `<id>`". Please add one follow-up entry per row. The same list is in the body of the pull request.

| Entry | Requirement | Defect | File |
|---|---|---|---|
| `GDR-GEN-3` | GDR-GEN-3 | The row `INVALID` of `FormsOutcome` and its Javadoc name "a person field without a known pseudonym"; no code of `git-forms` checks a person field. | `doc/requirements/general.adoc` |
| `GDR-GEN-3` | GDR-GEN-3 | `GitIdentity` of `git-core` declares `throws IOException` on its public methods; the requirement makes an unexpected I/O failure the outcome `FAILED`, not an exception. | `doc/requirements/general.adoc` |
| `GDR-STORE-19` | GDR-STORE-19 | The bullet "The author pseudonym of every save must come from it" is not enforced; the caller passes the author to the save. | `doc/requirements/git-store.adoc` |
| `GDR-STORE-21` | GDR-STORE-21 | Met in part: a blob or commit that a pack stores as a delta, or that is the delta base of an object read, is loaded whole; a limit of JGit 7.8.1.202611041320-r, accepted for commits on 2026-12-03 and recorded for blobs. | `doc/requirements/git-store.adoc` |

Questions the owner left open in this plan (no follow-up entry, recorded as open questions in the concepts): whether the libraries get a catalog write path and where a catalog change is saved (`doc/concepts/directory-and-catalogs.adoc`); whether an unbound prefilled entry expires (`doc/concepts/data-protection.adoc`).
