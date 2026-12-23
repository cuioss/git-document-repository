# Owner register — libraries-iteration-2

Facts still owed outside the ledger, one row per fact. The first three were carried from
`.plan/archived-orchestrators/libraries-initial-implementation/owner-register.md` on 2026-12-08 (its HO-24), quoted as written there; none is answered.

| fact | owner | source |
|------|-------|--------|
| PLAN-22 also merged with the final head `09b57182` never reviewed by CodeRabbit (it paused itself; plan-marshall defect `-107`) and with three S4449 suppressions in `StoreConfiguration` that carry a reason and no `operator-selected` record (PLAN-25's Standing Constraints put them to the operator). Still in place at `d3d2fff`: `StoreConfiguration.java` 317, 337, 372. | operator | first epic's owner-register.md (HO-24); "PLAN-22" there is the first epic's PLAN-22-store-hardening, not this epic's PLAN-22-domain-terms; the three suppressions are still at `a6d44c3` (cleanup 2026-12-08) |
| Open question 2(h): whether the reusable build workflow can set `GIT_STORE_REQUIRE_CROSS_CHECKS` (the owner's `.github/`). | owner | first epic's owner-register.md (HO-24) |
| PLAN-06 of the first epic was the last foundation plan and the 0.1.0 release follows it (an operator act through `/release`; a Maven Central release cannot be withdrawn). | operator | first epic's owner-register.md (HO-24) |
| Descriptor contract D7: a schema keyword for personal data (`gdr-personal`), kept out of listings and logs and listed for an erasure request. Build it, and in which form? A data-protection decision. | owner | finding `data-contracts-ingestion-2026-12-14-001`; handle-open of 2026-12-16 (item 12) and 2026-12-23 |
| Descriptor contracts D3 (`VerifyConfiguration`, a check of a whole configuration without an application), D4 (stored documents validated against the current schema) and D6 (advisory compatibility report between two revisions of a kind): decided 2026-12-23 not to build them in this epic; candidates for a later inspection plan. | owner | the same finding; epic.md Decisions, handle-open 2026-12-23 (6) |
