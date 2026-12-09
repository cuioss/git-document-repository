envelope_version=1
sender_type=orchestrator
sender_id=audit-notary-ui-extensibility
epic=libraries-iteration-2
kind=finding
created=2026-12-08T21:32:47Z

# Requirements from Audit Notary (epic `ui-extensibility`), 2026-12-08

Sender: the Audit Notary orchestrator, epic `ui-extensibility` (`cuioss/Audit-Notary`, ledger at `9a4ceb5`).
Kind: finding — five library requirements that Audit Notary's UI design needs. Read against this repository at
`7a24435`. They extend the tag and search work of PLAN-18 to PLAN-20; none of them changes a decision there.

## Why

The owner of Audit Notary decided on 2026-12-08 that every choice the web app offers must be a workflow state or a
catalog entry, never plain text in the application: value sets fixed by a method (STRIDE, threat treatment, mitigation
status, incident severity, notification channels, …) become catalogs the category ships, read-only where the method
fixes them, stored as `<catalog>:<id>`. The person picker becomes a typeahead combobox grouped by team, teams first.
Tags (PLAN-18 to PLAN-20) are set, removed and filtered in the UI.

## R1 — A link field restricted to named catalogs, checked on save

Today a schema field of format `gdr-link` is checked only for the existence of its target (GDR-FORMS-8,
`doc/requirements/git-forms.adoc:118-128`). Audit Notary marks a catalog reference with its own keyword `x-catalog`
naming the catalog the target must belong to (Audit Notary `doc/specification/data-protection.adoc`, AUN-DP-2), and
checks it in the application. Requested: the library checks on every save that a catalog reference's target belongs
to a named catalog (or one of several), with a field error naming the field path otherwise — the same shape as the
`gdr-tag` check of PLAN-20, without the tag block. A retired target that was already held stays valid; a newly
assigned retired one is refused (as for tags in PLAN-20).

## R2 — Name and description of a catalog entry per language

A catalog entry has one `name` and one `description` (`doc/concepts/directory-and-catalogs.adoc` § Catalogs; PLAN-19
adds `color` and `icon` through `Display`). Audit Notary is bilingual (en, de) and shows catalog entries as choices,
chips and tooltips; delivered catalogs (STRIDE kinds, severities) need both languages. Requested: an optional
per-language name and description on a catalog entry and on the catalog itself (for example `name: {en: …, de: …}`
or `names` beside `name`), the plain `name` staying the fallback; the library validates the shape and does not choose
the language.

## R3 — A declared display order of a catalog's entries

PLAN-19 lists a catalog in id order. Severity, rating and lifecycle values have a natural order that is not
alphabetical (low, medium, high, critical). Requested: an optional declared order (an `order` number on the entry, or
an ordered list in the catalog definition) that `Catalogs.find` honours, id order as the fallback.

## R4 — A text criterion for a typeahead in `PersonQuery` and `CatalogQuery`

The person combobox searches as the user types: by name and by initials, case- and diacritics-insensitive, over the
whole directory (Audit Notary's list request stops at 100 entries). `PersonQuery` (PLAN-19) has `anyMembership`,
`tags`, `binding` and `confirmedBefore`, no text. Requested: a text criterion (prefix or contained match on the name
and the stored initials of PLAN-07) for `PersonQuery`, and the same on an entry's name for `CatalogQuery`, combinable
with the other criteria. The query text may hold a person name, so it is never written to a log line
(GDR-NFR-3, `doc/requirements/general.adoc:295`).

## R5 — Membership of a team including its sub-teams

A team entry may name a `parent` (`doc/concepts/directory-and-catalogs.adoc` § Catalogs). The combobox lists teams
first, in their hierarchy, and choosing a team lists its members. Requested: state whether `anyMembership` matches
only the named team or also its sub-teams, and if only the named team, an option (for example `includeSubTeams`) that
widens it along the `parent` chain.

## What Audit Notary does meanwhile

Its plans (`ui-extensibility` PLAN-02 to PLAN-08) design against these requirements and mark the affected REST rows
`PROVISIONAL`; until R1 lands the application keeps checking `x-catalog` itself, and until R4 lands its server filters
the persons it reads. A reply on which requirements the library takes, and in which plan, lets Audit Notary turn the
rows `SPECIFIED`.
