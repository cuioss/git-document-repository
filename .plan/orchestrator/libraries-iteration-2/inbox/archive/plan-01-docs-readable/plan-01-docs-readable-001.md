envelope_version=1
sender_type=plan
sender_id=plan-01-docs-readable
epic=libraries-iteration-2
kind=landing
created=2026-12-09T10:35:27Z

# PLAN-01 landing: readable documentation

PLAN-01 (`libraries-iteration-2`) landed in six PRs, one per deliverable. Each was cut from `main` after the previous one merged and merged on the owner's word. The plan ran in one direct session: no `/plan-marshall`, no runbook.

| Deliverable | PR | Merge commit | Merged |
|---|---|---|---|
| 1. Writing rules and `AGENTS.md` | #124 | `7a24435` | 2026-12-08 |
| 2. Index, concepts, ADRs, client document, diagrams | #125 | `04ca9cc` | 2026-12-08 |
| 3. Requirements | #127 | `f74a63f` | 2026-12-09 |
| 4. `git-core` and `git-testing` | #128 | `a63166f` | 2026-12-09 |
| 5. `git-store` and `git-timestamp` | #129 | `d1373fe` | 2026-12-09 |
| 6. `git-forms` and `git-directory` | #130 | `89445b3` | 2026-12-09 |

## Done-when, at `89445b3`

- **`verify` passes.** `status: success`, 3129 tests, on the head of #130; every PR's CI was green, Java 21, 25 and 27.
- **Links.** `verify-links` (`pm-documents:ref-asciidoc`) reports `broken_links: 0` for `doc/`, `README.adoc` and each module directory.
  - Measured per directory: run over the whole repository, the checker also reports 19 broken links in archived drafts under `.plan/local`, which are not documentation.
  - Not rendered: `asciidoctor` is not installed here.
- **"reactor".** It remains only where it must:
  - the anchor ids `reactor-wide-design`, `reactor-build-checks` and `reactor-dependencies` of `git-core/doc/design.adoc`, kept for inbound links from requirements, concepts and Audit-Notary;
  - the ADR-0004 file name;
  - the writing rule that names the word (`doc/README.adoc`).
- **Paragraphs.** No paragraph is over 8 lines (`para.awk`, consecutive non-empty prose lines). The worst before → after:
  - `doc/README.adoc` 81 → 3;
  - `git-forms/doc/design.adoc` 80 → 7;
  - the `git-store` design 55 → 7;
  - the `git-directory` design 52 → 6.
- **Every module README has a diagram.**
- **The pseudonym section exists:** `git-directory/doc/design.adoc#pseudonyms`.
- **`AGENTS.md`** has one "Current state" paragraph per module, each ≤ 12 lines.
- **Line counts.** Per-file line, word and paragraph counts, before and after, are in each PR body.

## What changed, per deliverable

1. **#124, writing rules and `AGENTS.md`.**
   - The writing rules became a short section of `doc/README.adoc`.
   - `AGENTS.md` "Current state" was split into one paragraph per module, naming the entry types (`git-store` names `CommitParsing` and `StoreEvents.Emission`) and linking to the module README.
2. **#125, index, concepts, ADRs and diagrams.**
   - 29,813 → 23,394 words over 20 files.
   - The 81-line status paragraph became the _State_ column of the requirements table.
   - New `module-structure.svg`, with the planned messaging modules dashed.
   - `save-sequence.svg` corrected: only a refused lease retries, and the outcome is "credentials invalid".
   - The PDF dropped from `document-shape-pipeline.svg`.
   - Carried findings fixed: the applied-draft debug line and the first-login draft claim. ADR decisions keep their meaning.
3. **#127, requirements, in reference-spec style.**
   - GDR-NFR-4 reworded (HO-14).
   - The owner's answers applied:
     - GDR-GEN-5: EasyMock for doubles of simple functional contracts, `cui-test-generator` for data and ranges;
     - GDR-DIR-2: `MALFORMED` for a line feed and an unpaired surrogate;
     - GDR-DIR-7: an open-defect note.
   - Also: the e-mail role mapping restored in GDR-STORE-8, and the checkpoint-tag immutability made unconditional in GDR-STORE-16.
4. **#128, `git-core` and `git-testing`.**
   - New diagrams: `incore-compare-and-swap.svg` and `git-testing-fixtures.svg`.
   - 175 JGit comment citations moved to 7.8.1, each claim checked against the 7.8.0 → 7.8.1 source diff (18 classes changed).
   - The design names the five managed versions.
5. **#129, `git-store` and `git-timestamp`.**
   - New diagrams: `store-reference-layout.svg`, `anchoring-cycle.svg` and `timestamp-token-sequence.svg`.
   - The `git-store` design is 20 % shorter. 37 JGit comment citations moved to 7.8.1.
   - Review fixes:
     - the due-check trigger conditions;
     - the timestamp provider is called holding the anchoring lock;
     - the debug-logging guard is best effort;
     - replacing a provider means selecting the new instance and reopening the writer.
6. **#130, `git-forms` and `git-directory`.**
   - New diagrams: `transition-run.svg`, `stage-lifecycle.svg`, `directory-layout.svg` and `first-login.svg`.
   - The pseudonym section, under GDR-DIR-2.
   - The `Catalogs.attach` and `GitPersonDirectory.attach` failure rows now describe the try-with-resources `AttachRollback`.
   - Carried fixes:
     - `save` of a bound entry is `REFUSED`;
     - the garbled outcomes row is split;
     - no draft before `saveDraft`;
     - `TransitionSecretsTest` is named.
   - Five JGit comment citations moved to 7.8.1.
   - Review fixes:
     - the four-eyes verifier example looks the author up per document;
     - the resolver also runs outside the save locks for unchanged saves and resumed releases.

## Open questions for the owner

1. **ULID sentence (deliverable 6).** The plan says the sentence on *why* a document's directory is named by the ULID stays, sourced from the `DocumentLayout` Javadoc. Neither the Javadoc nor the design ever gave a reason, only the fact. Nothing was invented. Should PLAN-11, which redraws the directory, write the reason?
2. **`ENTRY_EXISTS` versus `NOT_BINDABLE`.** The plan says the save refuses `ENTRY_EXISTS` when `persons/<pseudonym>.yaml` exists. That holds for `saveUnbound` only. `create` answers the same collision with `NOT_BINDABLE` (`GitPersonDirectory` 1018-1019, 1635). It also keeps the held pseudonym, so a retry meets the same refusal until the application calls `drop`. Documented as is; changing it is a behaviour change.
3. **GDR-DIR-2 refusal precedence (CodeRabbit on #127).** The four methods check in different orders:
   - `pseudonym`, `login` and `bind` check `UNAVAILABLE` before the subject hash;
   - `create` checks name, memberships and subject hash before the directory state.

   Should one order be defined and the four aligned? This is a behaviour change, not done.
4. **Javadoc that disagrees with the documents (code, not changed):**
   - The `GitPersonDirectory` class Javadoc still says a refused or failed save "leaves the draft … until the draft expiry removes it". No draft exists before `saveDraft`, and the store schedules no expiry.
   - `GitStoreLogMessages.WARN.RELEASE_INCOMPLETE` (PLAN-34 L3-1).
   - `SignatureVerification`: "OutOfMemory" versus `ExceedsByteArrayLimit` (PLAN-34 L3-5).
   - `TimeStampTokens.java` 70-73 cites "RFC 5035, 5.4"; the design cites "RFC 5035, 2, the new text of RFC 2634, 5.4".
5. **`pom.xml`.** The comment above `slf4j-api` says 2.0.19; the managed version is 2.0.20.
6. **JGit 7.8.1 follow-ups, not investigated:**
   - **Lock-directory race.** `RefDirectoryUpdate.unlock` now deletes the empty parent directories of an abandoned lock on a new reference. In principle this races with another writer creating a lock in the same `refs/drafts/<pseudonym>/` directory: an `IOException` instead of `LOCK_FAILURE`. No documented claim depends on it.
   - **`ConcurrentWritersTest`.** Its race forms were observed on 7.8.0 and not re-observed on 7.8.1; the test passes.
   - **Fetch.** `FetchProcess` 7.8.1 skips invalid destinations ("funny ref") before an update exists; the documented claim still holds.
7. **Test display names.** Two `@DisplayName` strings still name 7.8.0 (`RemotePolicyTest.java:144`, `StoreReferencesTest.java:331`). Both claims hold on 7.8.1. They are strings, not comments, so they were left under "no code change except comments".
8. **Word targets not met (facts kept instead):**
   - `git-forms/doc/design.adoc` −9 %;
   - `git-directory/doc/design.adoc` −7 %, −15.5 % without the new pseudonym section;
   - `git-timestamp` design −4 %;
   - `git-forms/doc/usage.adoc` −1 %: the dependency table moved in, and the examples became compilable.
9. **Process.**
   - One review-content pass per file and one link and format pass were run.
   - No file needed a second content pass that found new problems.
   - Review-bot findings were handled within each PR. Most were qualifications lost while shortening, which is the recurring risk of this kind of rewrite.
