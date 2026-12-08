# Owner register — libraries-initial-implementation

Facts still owed outside the ledger, split out of relocated `epic.md` entries (one row per fact, quoted as written).

| fact | owner | source |
|------|-------|--------|
| **Carried 2026-12-08 to `libraries-iteration-2/owner-register.md` (HO-24).** PLAN-22 also merged with the final head `09b57182` never reviewed by CodeRabbit (it paused itself; plan-marshall defect `-107`) and with three S4449 suppressions in `StoreConfiguration` (289, 309, 344) that carry a reason and no `operator-selected` record (PLAN-25's Standing Constraints put them to the operator). | operator | epic.md § Open Defects, relocated to history.md § "Open Defects settled — incomplete landing records of PLAN-01 to PLAN-34" |
| **Carried 2026-12-08 (HO-24).** Open question 2(h): whether the reusable build workflow can set `GIT_STORE_REQUIRE_CROSS_CHECKS` (the owner's `.github/`). | owner | epic.md § Open Defects, relocated to history.md § "Open Defects settled — incomplete landing records of PLAN-01 to PLAN-34" |
| ~~The plan-marshall configuration is stale (0.1.2210 against 0.1.2237): `/marshall-steward`.~~ **Settled 2026-12-07:** the operator ran `/marshall-steward`; executor 0.1.2254 (restart-check). The registry pin of one entry (0.1.2184) is plan-marshall's meta-repository's `registry_pin.py --apply`, not this repository's. | operator | epic.md § Open Defects, relocated to history.md § "Open Defects settled — incomplete landing records of PLAN-01 to PLAN-34" |
| **Carried 2026-12-08 (HO-24).** PLAN-06 is the last foundation plan and the 0.1.0 release follows it (an operator act through `/release`; a Maven Central release cannot be withdrawn). | operator | epic.md § Watches, relocated to history.md § "Watches settled — PLAN-07 to PLAN-17 module surfaces, and the PLAN-06 0.1.0 sequencing question" |
