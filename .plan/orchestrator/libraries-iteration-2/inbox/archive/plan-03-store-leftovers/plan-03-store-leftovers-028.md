envelope_version=1
sender_type=plan
sender_id=plan-03-store-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-13T12:25:55Z

# Candidate lesson: PR review found identity races that the in-plan reviews missed

- Source: automatic-review signal; 15 review-bot findings remediated in run (pr-comment, resolution fixed), PR #150, CodeRabbit
- Fixed findings include: f4b379, d03228, e557f0, 2aa922, e37ba5, c15ac0 (identity cluster, fixed by TASK-023, 5ef42da); 7ecec3 (git-forms/doc/usage.adoc borrowed repository handle), 1356e8 (git-store/doc/design.adoc pinned retry after branch moved), 3fb534 (git-store/doc/usage.adoc email persistence exception); 537f0c, 778c4e, b5e20a (TASK-024..026)

## Observation

After functional and code review passed in-plan, CodeRabbit raised several Major data-integrity findings: replacing the store-side Author with a Caller that the store resolves again at each call let concurrent drop/login/bind change the identity between draft read, staging, save and restoration of one operation. The fix was an operation-scoped identity in StoreWriter (TASK-023). Smaller documentation findings stated exceptions the docs left out (borrowed handle not to be closed, commit.email address persistence, pin guard after branch moved).

## Possible rule

When a change moves identity resolution from the caller into the store, review every multi-call operation for re-resolution between its calls, and add concurrent drop/login/bind interleaving tests before the PR.
