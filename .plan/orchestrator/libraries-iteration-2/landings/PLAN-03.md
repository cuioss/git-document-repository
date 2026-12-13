# PLAN-03 landing: `git-store` leftovers

epic: libraries-iteration-2
workstream: WS-02
PR: cuioss/git-document-repository #150 (`fa93308`), merged through the queue; base `673930d` (97 files, +5058/-1214)
message: `plan-03-store-leftovers-044.md` (`landing-check`: `complete: false`; the three review counts are `unknown`)

## Deliverable fidelity vs spec

| Spec deliverable | Fidelity | Note |
|---|---|---|
| 1 Author from the person directory | shipped-modified | A `Caller` replaces `Author`; one identity per operation (`AuthoredWrites`, `Caller.expecting`), added after PR review; the NOTE under GDR-STORE-19 is gone. |
| 2 Version bound | shipped-as-specified | `v999999999` refused, tested. |
| 3 Carried items | shipped-as-specified | Table in the PR body; two items "no longer valid" (L3-4 copy that throws, L3-4 stale JGit claims). The owner-register row `GIT_STORE_REQUIRE_CROSS_CHECKS` was not done, as the spec excluded it. |
| 4 Bare-clone accessor | shipped-modified | `StoreWriter.repository()` exists; no main code uses it yet (PLAN-06 does). |
| 5 Missing tests | shipped-as-specified | Three test classes; one behaviour change found by them, kept by the owner. |
| 6 EasyMock and holder test | shipped-as-specified | Test scope only; `GitStoreLogMessagesTest`; `FailingSigningKeySource` stays hand-written (owner). |

The plan counted ten deliverables where the spec lists six; the split is the outline's.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, reason: depth of a 97-file merged read, separate context). No build.
**Verdict: no blocker. The author cannot be chosen through draft, save or finalize (`AuthoredWrites`, `StoreWriterSignatureTest`). One major for the owner, one disclosure gap, the rest minor.**

Re-read by the orchestrator at `fa93308` (column "re-read").

| id | severity | finding | re-read |
|---|---|---|---|
| M1 | major | `GitPersonDirectory.pseudonym()` returns the pseudonym a first `login()` holds in memory to every thread and writer (`GitPersonDirectory.java:723-735`). Writes for that person are authored under a pseudonym with no entry; if the person later binds to a different one, those commits are orphaned. This is the owner's own decision of 2026-12-08 (third grilling, Q2), and it sits against decision (d), "a person the directory does not know refuses the write". Owner question. | yes |
| M2 | major | The new "must" lines of `doc/requirements/git-store.adoc` (version ceiling, expiry returns a conflict at once, `Source-Commit` trailer and reserved keys) are traceable to an owner decision only for the ceiling and the expiry; the PR says "no rewrite beyond what the owner decided". Confirmation outstanding. | yes (lines), no (decision) |
| m1 | minor | The public `StoreWriter.open(..., SigningKeySource, ...)` overload is removed (three overloads at base, two now), with the `legacy` assertion of `AnchorEngineTest`; the PR's breaking-change list omits it. Follows from the spec. | yes |
| m2 | minor | `Source-Commit` is a reserved trailer key: an attestation or `commit.required-trailers` entry using it was valid and is now `MALFORMED` (`IdentityTrailers.java:105-109`, `StoreConfiguration.java:117-121`); not listed as a behaviour change. 0.1.0 is unreleased. | yes |
| m3 | minor | The PR says `repository()` is "used by `GitPersonDirectory`": no main code calls it. | yes |
| m4 | minor | The PR says the `---` rule applies to a finalize message and that a pinned completion reports `newerSaveExists=false`; `finalizeVersion` takes no message and the flag depends on the pinned commit (`DocumentFinalization.java:355-360`). | yes |
| m5 | minor | Trailer hardening stops at U+202E; the isolates U+2066 to U+2069 and zero-width characters pass (PR discloses). | no |
| m6 | minor | `GitPersonDirectory.pseudonym()` Javadoc (`:688-693`) reads absolute; a listener on the saving thread resolves a held pseudonym (PR discloses). The `expireDrafts` Javadoc lists only some causes of the immediate conflict. | no |
| m7 | minor | `PLAN-28 L3-4` "a list whose copy throws": no test pins what a throwing `toArray` does. | no (lead) |
| l1 | lead | No direct test of the `pseudonym()` "bound meanwhile" race on the writer path; `IdentityScopeTest` covers it at store level. | not shown |
| l2 | lead | The oversized-tag test uses an in-memory repository; a file-backed reader was not shown to behave the same (`SignatureVerification.java:277,299-306`). | not shown |

Removed tests: the leaf compared the four files the owner accepted and found the four hand doubles of
`StoreProvidersTest` replaced by stricter EasyMock mocks, the `legacy` assertion of `AnchorEngineTest` gone with the
overload (m1), the window test of `DraftExpiryTest` replaced because the lock now excludes the window, and
`GitPersonDirectoryTest` renamed and adapted. It counts five display-name changes where the plan says seven identities.
No security-relevant assertion is lost besides l1.

| rule | verdict |
|---|---|
| no broad catch or throw | conforms (new catches are `ServiceConfigurationError \| LinkageError` and similar) |
| no dependency beyond EasyMock at test scope; `.github/` untouched | conforms |
| log ids unchanged; holder test with a negative control | conforms |
| no public draft, save or finalize signature takes a pseudonym or an `Author`, with a test | conforms |
| requirements change only on the owner's word | not shown (M2) |
| Java 21, 25, 27; domain terms in the new documents | not shown by reading |

## Routing (profile `consolidating`)

- M1 goes to PLAN-06 as an inbound owner question (its surface holds `GitPersonDirectory`); l1 with it.
- l2 goes to PLAN-23 as a lead (it rewrites `SignatureVerification` reading).
- M2 is an owner confirmation, kept as a Watch, not a deliverable.
- No deliverable appended; minors stay here.

## Metrics and anomalies

- Tokens `142,078,630`; wall clock `211,163` s (58 h 39 min, waits for the operator included); `effort=high`,
  self-reported; `plugin_version` 0.1.2254. The dispatched total of the execute phase is overstated in the record
  (3,014,274 where 1,464,274 was measured).
- `65f0ec3` and `d1996a5` did not go through the local simplify, functional and code reviews again (operator, CI only).
  CodeRabbit reviewed up to `65f0ec3`; Sourcery refused the PR on size. The security-audit finalize step did not run.
- The `quality-gate` command ran plain `verify`; `verify -Ppre-commit` rewrote files during the work, all kept inside
  the change (lesson 042; Open Defect).
- The leaf could not reproduce "seven removed test identities".

## Routing and merge behavior

- `review-gate` re-read 2026-12-13: 0 open threads, 0 findings, `merge_allowed: true` (the landing reports `unknown`).
- Sonar 0 at the head, as reported. `cleanup_owed=false`.

## Reconciliation actions

- [x] row `status` → `shipped`; `pr`, `landing` stamped
- [x] PLAN-04, PLAN-06, PLAN-23 specs: inbound notes
- [x] candidate lessons: 005 to 008 and 023 to 028 consolidated into `2026-12-13-13-001` and `-002`; 042 recurred as an
  Open Defect; 001 to 004, 009 to 022, 029 to 041 and 043 concern `plan-marshall`, discarded here
- [x] epic.md, resume anchor, `queue-view.md`

## Follow-Ups

- **Operator:** M1; M2; the 65 plan-marshall candidates now owed.
