# WS-03: Contact attributes, profile image and initials in the directory

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

A person entry carries communication attributes (internal, e-mail, phone, ...) typed by a catalog of communication types, an optional user-provided profile image, and unique 2-3 letter initials as the name-based fallback (rendering stays in the UI); the data structure is shown as a diagram in the `git-directory` README.

## Scope

- In scope: `git-directory`, the read side of `PersonEntry` in `git-store`, the directory concept and requirements.
- Out of scope: Sending messages (WS-04).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-07-directory-contacts | staged | after PLAN-06, PLAN-17 and PLAN-21 |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
