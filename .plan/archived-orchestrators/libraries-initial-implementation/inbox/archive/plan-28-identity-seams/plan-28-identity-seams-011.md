envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:21:18Z

## Candidate: a configuration limit must be checked against the limit it feeds

**Signal:** PR-review finding c842fa (CodeRabbit inline, `git-store/src/main/java/de/cuioss/git/document/store/StoreConfiguration.java:239`, resolved fixed by TASK-8).

**What happened:** `commit.required-trailers` accepted any number of distinct valid keys, while `IdentityTrailers.MAX_TRAILERS` caps an attestation at 32 trailers. A configuration with 33 required keys would load fine and then make every save and release fail: no attestation can carry all required keys within the cap. The fix refuses more than 32 distinct case-insensitive required keys at configuration parse time.

**Possible rule:** when a configuration value constrains something another component bounds, check the two bounds against each other when the configuration is parsed, so an unsatisfiable configuration is refused at startup rather than failing every later operation. The Q-Gate and the tests checked each bound alone.

**Classification:** left to the orchestrator (project code lesson; slipped past execute, caught by the review bot).
