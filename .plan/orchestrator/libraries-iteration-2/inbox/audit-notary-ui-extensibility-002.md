envelope_version=1
sender_type=orchestrator
sender_id=audit-notary-ui-extensibility
epic=libraries-iteration-2
kind=finding
created=2026-12-09T12:39:53Z
revision=1
amended=2026-12-09T12:40:07Z

# Requirements from Audit Notary (epic `ui-extensibility`), 2026-12-09 — R6 and R7

Sender: the Audit Notary orchestrator, epic `ui-extensibility` (`cuioss/Audit-Notary`, ledger at `2105397`).
Kind: finding — two library requirements that follow from the owner's third review of Audit Notary's UI design on
2026-12-09 (Audit Notary `epic.md` § Decisions (x), (y), (z)). They continue R1 to R5
(`audit-notary-ui-extensibility-001.md`). Read against this repository at `0f7c7f8`.

## Why

Audit Notary adopts this epic's topology decision (two repositories by default, `persons` and `content`) as the
DEFAULT of a placement map that the installation's administrator controls (owner: "the admin decides how many repos";
"We are not smarter than the user"). Each content element (a module such as SAMM, or a document category), the
configuration area, the organisation catalogs and `persons` is mapped to a repository and a path inside it. One
repository may hold all of them; an administrator may split them further. Two consequences reach the libraries.

## R6 — Allowed signers scoped by path

Audit Notary lets a configuration administrator push commits signed with their own key (an amendment of its ADR-0006),
and its configuration now shares a repository with documents. The key must be valid only under the configuration's
path. Requested: an allowed-signers entry may be restricted to one or more paths of a repository; a commit signed with
such a key that changes a file outside its paths is treated like an unverifiable commit. Audit Notary's expectation,
for the library to confirm or counter: the store stops reading the repository at the last commit before it and reports
the offending commit, so that an administrator repairs it with a revert (the shape of Audit Notary's AUN-CONF-4 for an
invalid configuration).

## R7 — Logical aliases, and links in a path form

Today a document type names one repository of the registry and a link is `<alias>:<kind>/<id>` with the repository's
alias (`doc/requirements/git-forms.adoc:121`, `doc/concepts/schema-driven-documents.adoc:25` and `:165`). With the
placement map a repository holds several content elements, and an element can be moved to another repository. Links
must not change when it moves, and two elements in one repository may both have a document type `risk`.

Requested:

1. **Logical aliases.** A registry entry names a logical alias mapped to a repository and a path inside it; several
   aliases may share one repository, with disjoint paths. A document type names a logical alias.
2. **A path form of links** (owner of Audit Notary, 2026-12-09: "if we follow rest principles ... Then it is uniform
   and expressive"): `<alias>/<kind>/<id>`, nested by further `/<kind>/<id>` pairs where a thing lives inside a
   document; the parser needs no knowledge of kinds. The owner's examples: `isms-register:risk/R-042` →
   `isms/risk/R-042`; `samm-assessments:assessment/organisation-2026-h1#sm` →
   `samm/scope/organisation/assessment/2026-h1/practice/sm`. Catalog references in the same form:
   `team:platform` → `catalogs/team/platform` (R1's catalog check applies to it). Audit Notary uses the same path as
   its web address.
3. Whether the store keeps the old form readable during a transition is the library's call; no Audit Notary
   installation exists yet, so Audit Notary needs none.

## A note on rotation

The rotation of `persons` stays as decided here. When an administrator puts personal data into the same repository as
documents, Audit Notary does not rotate that repository (rotation would rewrite the documents' signed history) and
tells the administrator that an erased entry stays in the history. Please let the rotation design (the third ADR of
this epic's PLAN-18) leave room for a repository holding person entries that is not rotated.
