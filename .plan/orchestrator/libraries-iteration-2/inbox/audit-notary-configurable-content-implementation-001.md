envelope_version=1
sender_type=orchestrator
sender_id=audit-notary-configurable-content-implementation
epic=libraries-iteration-2
kind=finding
created=2026-12-26T21:08:46Z

# Requirement from Audit Notary: the name and the memberships of a bound entry can change

From the epic `configurable-content-implementation` of `cuioss/Audit-Notary`. Read at this repository's `23bd5ef`.

## Decision

The owner decided on 2026-12-26: a user may change the own name and memberships after the first login. Audit Notary specifies
it already: AUN-DIR-3 (`doc/specification/directory.adoc`) and the request `PUT /api/v1/directory/me`
(`doc/specification/rest-api.adoc`), whose body carries the name and one to five memberships.

## What stands against it

- GDR-DIR-2: "The name and memberships of a bound entry must stay fixed."
- `GitPersonDirectory` has no write for them. `saveContacts`, `saveTags`, `saveInitials`, `saveImage` and `confirm` write other
  fields, and an administrator may change the name and memberships of an entry until its binding only (GDR-DIR-7).
- `git-directory/doc/usage.adoc`, _A confirmation cannot change a team_, names two ways for the operator: erase and prefill,
  which gives the person a new pseudonym, or a commit outside the module. Neither serves a person who changes the own entry.

## Requirement

1. The name and the memberships of a bound entry change by an attested write of their own, by that person or an administrator,
   at any time, as the contacts and the tags do. The pseudonym, the subject hash and `since` stay.
2. At least one membership stays, and each team and role is checked as in a first login.
3. A saved change counts as a confirmation, or can be written with one in one commit. Audit Notary's request saves the name, the
   memberships and the tags together and answers `confirmedAt`.

## Left to this epic

- Whether it is one call or an extension of `confirm`, and what a concurrent change answers.
- What a changed membership means for documents that name the pseudonym, for the open tasks of a role and for a rule on two
  different persons.
- The GDR-DIR-2 text and the pages that repeat it: `doc/concepts/directory-and-catalogs.adoc` (_Staying Current_ among them) and
  the design and usage pages of `git-directory`.

## Urgency

Nothing waits for it today. Audit Notary needs it before its server answers `PUT /api/v1/directory/me` for a bound entry; that
work is not planned yet. The mock and the web app already behave this way.
