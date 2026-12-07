# WS-04: Messaging — model, API, SPI, local inbox

epic: libraries-iteration-2

> Charter document for one workstream. See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier
> contract.

## Charter

Two new modules: `git-messaging` (message model, `send(body, types...)`, channel SPI, mapping of catalog communication types to channels) and `git-messaging-inbox` (the application-local channel: inbox, done, workflow tasks). Every message links fully qualified to the document to edit.

## Scope

- In scope: The concept, ADR, requirements and module-structure documents; the two new modules.
- Out of scope: Implementations of external channels (e-mail, Teams): the application's, through the SPI.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-08-messaging-concept | staged | documents and owner decisions first |
| PLAN-09-messaging-module | staged | `git-messaging` |
| PLAN-10-messaging-inbox | staged | `git-messaging-inbox` |

## Sequencing and Surface Notes

- See `epic.md` § Queue annotations.
