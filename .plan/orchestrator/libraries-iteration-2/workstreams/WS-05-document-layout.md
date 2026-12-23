# WS-05: Document layout and name-based paths

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

Revise the stored layout of a document before 0.1.0 fixes it (operator, 2026-12-08): a slot for attached files, split
parts under `parts/`, the workflow's keys kept out of the schema's namespace, a numbered entry as a directory; and make
a repository readable by hand (name field, kind in the document, listing tool). The ULID stays the directory name and
the identity (owner, 2026-12-08, after the adversarial review of name-based directories).

## Scope

- In scope: `git-forms` (`DocumentLayout`, codec, transitions, schema keywords, a listing tool), `git-store`
  (`DocumentPaths`, release), ADR-0008, `doc/requirements/git-forms.adoc`, `doc/concepts/data-protection.adoc`.
- Out of scope: name-based directories (reviewed, dropped); the profile image of a person (WS-03, PLAN-07 uses the
  attachment slot); UI navigation.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-11-layout-revision | staged | after PLAN-17 and PLAN-21 (same files of `git-store` and `git-forms`; attachments through PLAN-21) |
| PLAN-12-name-slugs-concept | retired | adversarial review kept in `plans/archive/`; ULID stays |
| PLAN-13-name-slugs | retired | dropped with PLAN-12 |
| PLAN-14-document-inspection | staged | after PLAN-11 |
| PLAN-28-index-failure-containment | shipped | #218 `8f3aea01`, landings/PLAN-28.md |
| PLAN-29-personal-data-in-schemas | staged | after PLAN-16 and PLAN-20; the keyword `gdr-personal` (owner, 2026-12-23) |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
