# Epic: Libraries iteration 2 — leftovers, readable documentation, contact attributes, messaging

slug: libraries-iteration-2

> Hand-written narrative for one epic under `.plan/orchestrator/libraries-iteration-2/`. The layout and
> authority contract live in the central standard — see
> `persona-plan-orchestrator/standards/orchestration-model.md`. The ledger JSON files
> (`status.json`, the `queue/{PLAN-ID}.json` rows) and `resume_anchor.md` are the machine
> authority; any statement here that conflicts with them is stale prose.
>
> START HERE and the Ordered Queue are not in this file. They live in the generated,
> git-tracked `queue-view.md` next to it. `queue-view.md` is never hand-edited. A merge conflict in it is never merged by
> hand: merge the source files, run
> `python3 .plan/execute-script.py plan-marshall:plan-orchestrator:orchestrator regenerate-view --slug libraries-iteration-2`
> on the merged tree, and `git add` the result.

## Vision

The first epic (`libraries-initial-implementation`) built the six modules. This epic finishes what it left open and
adds what the application needs next. Four strands:

1. **Leftovers.** Every open finding and owner decision of the first epic (its handle-open of 2026-12-07, HO-1 to
   HO-21) lands in one container plan per module.
2. **Readable documentation.** Fewer words, no filler ("reactor" nearly everywhere), no text walls, and diagrams
   where a picture explains faster. Done by Claude Code directly, not through plan-marshall or a runbook.
3. **Contact attributes, image and initials in the directory.** A person gets communication attributes (internal,
   e-mail, phone, ...) typed by a catalog of communication types, an optional profile image the user provides, and
   unique 2-3 letter initials as the name-based fallback; the UI renders them. Shown as a diagram in the `git-directory` README.
4. **Messaging.** Two new modules: `git-messaging` (message model, `send(body, types...)` API, channel SPI and the
   mapping from catalog types to channels) and `git-messaging-inbox` (the application-local channel: inbox, done,
   tasks of a workflow). Every message carries a fully qualified link to the document to edit.
5. **Tags and search** (added 2026-12-08). Tags are entries of tag catalogs (for example a company) that persons
   and documents carry and that queries filter on ("every person of `company:gip`"); every search of the libraries
   becomes `find(<query record>)` through one read-access convention, before 1.0.

Done when every staged plan has landed and nothing the first epic left open is untracked.

(Carried verbatim; history.md:18-38.)

## Queue annotations

Digest of generation 6 (condensed 2026-12-25); the full text is `history.md:2637-2653`.

> ↪ Archived to history.md § "Queue annotations settled up to the landing of PLAN-37 (2026-12-26)" — the annotations of PLAN-24, 30, 31, 33, 34 and 36 to 42 up to their landings and emits
> ↪ Archived to history.md § "Queue annotations settled up to the landing of PLAN-35 (2026-12-27)" — the landings of PLAN-37, 41 and 42, the split of PLAN-35, the staging of PLAN-43 and PLAN-44
> ↪ Archived to history.md § "Queue annotations settled up to the landings of PLAN-43 and PLAN-44 (2026-12-27)" — the landing of PLAN-35, the start of PLAN-43 and PLAN-44
> ↪ Archived to history.md § "Queue annotations settled up to the landings of PLAN-45, PLAN-46 and PLAN-47 (2026-12-27)" — the landings of PLAN-43 and PLAN-44, the start of PLAN-45, the staging of PLAN-46 and PLAN-47
> ↪ Archived to history.md § "Queue annotations settled up to the landing of PLAN-50 (2026-12-27)" — the landings of PLAN-45, PLAN-46 and PLAN-47, the staging and the start of PLAN-48, PLAN-49 and PLAN-50
> ↪ Archived to history.md § "Queue annotations settled up to the landing of PLAN-49 (2026-12-28)" — the start of PLAN-48 and PLAN-49, the landing of PLAN-50, the staging of PLAN-51
> ↪ Archived to history.md § "Queue annotations settled up to the landing of PLAN-48 (2026-12-28)" — the run of PLAN-48, the landing of PLAN-49, the staging of PLAN-51 and PLAN-52
> ↪ Archived to history.md § "Queue annotations settled up to the landing of PLAN-51 (2026-12-28)" — the landings of PLAN-48 and PLAN-53, the start of PLAN-51
> ↪ Archived to history.md § "Queue annotations settled up to the landings of PLAN-52, PLAN-54 and PLAN-55 (2026-12-29)" — the landing of PLAN-51, the runs of PLAN-52, PLAN-54 and PLAN-55
> ↪ Archived to history.md § "Queue annotations settled up to the landing of PLAN-58 (2026-12-29)" — the landings of PLAN-52, PLAN-54 and PLAN-55, the run of PLAN-58
- **PLAN-58 shipped 2026-12-29** (#295 `fc890711`, landings/PLAN-58.md): no blocker, no major. Step 2 of ADR-0019 (P-B in `inbox/archive/rb-54-workflow-engine-comparison/`) can follow; it works in the files PLAN-56 and PLAN-57 change
  in `git-forms`. Its dependency resolves: `workflow-core` `0.1.0-SNAPSHOT` lies in the snapshot repository of Maven Central (read 2026-12-29, built 2026-12-27).
- **#296 `666e3a56` moved the module paragraphs of `AGENTS.md` to `doc/module-reference.adoc`** (operator, outside the epic): a spec staged from now on names that file. PLAN-56 and PLAN-57 have taken it in.
- **PLAN-59 is staged and emitted 2026-12-29** (operator: engine step 2; WS-09; 6 deliverables; `git-forms`, two readers of `git-messaging-inbox`): step 2 of ADR-0019. It shares `ListDocuments.java` with PLAN-56 (#297 open) and documents of `git-forms` with PLAN-56 and PLAN-57 (#298 open).
- **PLAN-56 runs since 2026-12-29** (operator; WS-08; 5 deliverables; `git-core`, `git-store`): a damaged reference stops its own branch or draft and no save of another user; with NEW-STORE-D-1, m2 of landings/PLAN-48.md and the minors of PLAN-55.
- **PLAN-57 runs since 2026-12-29** (operator; WS-08; 5 deliverables; `git-forms`): the bound of a schema check, the majors of PLAN-52.
- The operator sends the 29 corrections of the client pages to `cui-workflow`; they stand in the same archived message. 3 and 12 are incomplete (landings/PLAN-54.md).
- PLAN-56 and PLAN-57 share `doc/duties.adoc`, the module reference and documents of `git-forms`: whoever lands second takes `main` in.
- Waiting minors: m1 of landings/PLAN-49.md and m1 of landings/PLAN-58.md go with SEC-B-4 and SEC-B-8, m2 of landings/PLAN-58.md with step 2, m2 of landings/PLAN-54.md with step 4 of ADR-0019.
- **Then the other medium findings** of the quality report, grouped by cause, with the leftovers in landings/PLAN-30.md § Routing. Candidates:
  the save (6), the index (3) and the rest of the drafts (2) of `git-store`; what
  `VerifyFourEyes` reads on a shallow clone and of unsigned commits (SEC-B-4, SEC-B-8), before or after step 2 of ADR-0019, which works in the same class.
- The Audit-Notary side of WS-06 is `handover-audit-notary.md`, carried by the operator; nothing is written there from this epic.
- Closed: the emit of PLAN-30 and PLAN-31, the landings of PLAN-10 and PLAN-29 (history.md:2637-2653).

## Decisions

- 2026-12-07 — **Epic created** (operator: "prepare the next orchestrator. It should consist of all leftovers of this
  one and some new topics"). Answers to the init questions: parallelization scope **2**; plan profile
  **consolidating** (a landing's residue is appended to the open staged plan of the same module); messaging in **two
  modules** (`git-messaging` with model, API, SPI and catalog mapping; `git-messaging-inbox` with the local
  implementation); document structure **kept and documented** (see below).
- 2026-12-07 — **Document structure: already there, kept.** The operator asked whether a document is a directory
  with fixed file names (`meta.json`, `data.json`, `text1.adoc`, ...). It is, for a per-document kind
  (`DocumentLayout`, `git-forms`, ADR-0008): `<collection>/<ulid>/` holds `document.yaml` (the structured fields and
  the state), `narrative/<name>.adoc` (free-text fragments), `<property>.yaml` per split part (`gdr-split`) and
  `report.adoc` (generated output); a numbered kind stores one `<collection>/<number>.yaml` beside `.counter`. Who
  changed what and why is in the commit and its trailers, not in a meta file. Differences to the idea: the directory
  is named by the ULID, not the document name (names change, keys must not); YAML, not JSON (ADR-0008); no meta file.
  The operator chose to keep it and document it: PLAN-01 deliverable 6 adds the diagram to the `git-forms` README.
- 2026-12-07 — **Leftovers carried over** from `libraries-initial-implementation` (its `epic.md` § Decisions
  "handle-open 2026-12-07", HO-1 to HO-21, and its Open Defects; landing records under its `landings/`): routed as
  HO-5 decided — one container plan per module (PLAN-02 to PLAN-06) — plus PLAN-01 for the documentation decisions
  (HO-14, HO-18, the PLAN-33/PLAN-34 text findings, the JGit 7.8.0 citations). Its `owner-register.md` (0.1.0 release
  via `/release`, the S4449 suppressions, `GIT_STORE_REQUIRE_CROSS_CHECKS`) stays the operator's and is not a plan.
  The first epic closes after PLAN-35's landing analysis.
- 2026-12-07 — **Profile image and initials** (operator: "some kind of gravatar ... a storage of user provided images, and if not there the name based variant ... the directory must provide unique 2-3 letter combinations. The visuals stay in the UI"). Appended to PLAN-07 (same surface, consolidating profile) as deliverables 4 and 5 through `corpus append-deliverable`; PLAN-07 now has five deliverables, under the cap of six.

- 2026-12-08 — **Document structure revisited, supersedes "kept" of 2026-12-07.** The operator chose all four
  revisions (attachment slot `files/`, split parts under `parts/`, the workflow keys out of the schema's namespace,
  a numbered entry as a directory) → PLAN-11, and added name-based directories (operator: "create name slugs ...
  resolve a name conflict using a yyyy-mm-dd suffix, on collision number it ... no document name, number the document
  types ... if the name or type changes, adapt the stored name (git mv) ... ULIDs are not easy to navigate") with an
  adversarial review of the conflicts → PLAN-12 (concept, ADR, the 14 findings and their owner questions) and
  PLAN-13 (implementation). The review's core: the ULID stays the identity (references, tags, links, commit
  messages), the slug is only the location; uniqueness needs a shared reservation by compare-and-swap, since every
  document is saved on its own branch; drafts must map relative paths across a rename; the date suffix comes from the
  ULID's timestamp in UTC; names in paths are personal data that erasure cannot remove from history. New workstream
  WS-05. PLAN-07's image uses PLAN-11's slot.

- 2026-12-08 — **ULID stays the directory name; name-based paths dropped.** After seeing that ULIDs are time-ordered
  (operator: "the ULIDs are time ordered, that is excellent. I agree with your analysis and we keep the ULID as
  directory name"), PLAN-12 and PLAN-13 are retired and archived; the adversarial review stays readable in
  `plans/archive/PLAN-12-name-slugs-concept.md`. The operator's follow-up (is name / type retrievable from
  `document.yaml`? — today: type only as the collection directory via `kinds.yaml`, name only if a kind's schema has
  one) is answered by PLAN-14 (operator: "yes, do it"): the name field `gdr-title`, the kind in the reserved block of
  PLAN-11, a listing tool that writes nothing. Kept from the review: no name in a commit message, creation time from
  the ULID in UTC. Correction recorded: the review's first alternative took the first 8 ULID characters as suffix,
  which are timestamp only, not unique; fixed in the archived spec before the drop.

- 2026-12-08 — **Workflow features placed (WS-06).** The operator asked how workflows are supported against the
  Audit-Notary mock UI and then: "plan the updates, but reconsider the correct location of each aspect. Both are not
  released yet ... the feature set is defined by the UI, but we need to decide where something lives sensibly."
  Placement rule: library for what must hold for every writer and be verifiable from the repository; library declares
  and calls, application decides, where login or rights are needed; application for presentation and domain
  configuration. Result: PLAN-15 (one workflow format, rights by callback, possible transitions, `Transition` trailer),
  PLAN-16 (frozen state, reopen on save, reviewed-revision release, opt-in four-eyes with CI check, deadline offset /
  met-by / status), two questions added to PLAN-08 (agent release requests, assignment), and the placement table with
  the Audit-Notary to-dos in `handover-audit-notary.md` (including its broken links to
  `doc/specification/git-forms.adoc`).

- 2026-12-08 — **PLAN-35 of the first epic landed (PR #118, `d3d2fff`); its findings are routed here** (the first
  epic's HO-22, threshold 70, the operator's "do so"). The four majors and their kin become **PLAN-17-callback-failure-policy**
  (WS-02): what the libraries do around a propagating callback exception — the index not blocked by one document, the
  directory failing closed, an ended schedule seen, a completed write's outcome reaching its caller, malformed commits
  converted everywhere. The minors fold into PLAN-01 (1, 6), PLAN-02 (3), PLAN-03 (3, 5), PLAN-04 (4), PLAN-05 (1). The
  owner's open rows of the first epic (S4449 suppressions, `GIT_STORE_REQUIRE_CROSS_CHECKS`, the 0.1.0 release) move to
  `owner-register.md` here (HO-24). The container plans' "waits for PLAN-35" condition is met.

- 2026-12-08 — **Plans grilled with the owner; 37 decisions written into the specs** (the operator ran
  `/grill-me` on the plans; every recommendation accepted except Q36). Sequencing: PLAN-17 runs after PLAN-04 and
  PLAN-06 and before the feature chain (PLAN-11 depends on it); PLAN-07 depends on PLAN-06 and PLAN-17, may run beside
  PLAN-11, and stores the image as `persons/<pseudonym>.<ext>` (a person is not a `git-forms` document directory);
  PLAN-10 depends on PLAN-09 and PLAN-16. PLAN-01: one PR per deliverable in order, the document-directory diagram
  left to PLAN-11, re-emitted with the new prompt; the other plans still wait for all of it. PLAN-03: the person
  directory's own writes are authored by the pseudonym it assigned (no recursion at first login), and the save and
  release callers in `git-forms` and `git-directory` are adapted in the same plan. The owner questions of PLAN-07, 08,
  11, 14, 15, 16 and 17 are decided and recorded in each spec. Two proposals of PLAN-17 (suppress onto the first
  listener exception; wrap the outcome in an exception) needed a catch of an unknown type and were replaced by
  catch-free mechanisms: no new exemption from the no-broad-catch rule. Messaging: open type ids with `INTERNAL` and
  `EMAIL` constants, `send(sender, attestation, body, types...)`, the link from `messaging.link-template`, the inbox in
  Git with one document per message, retention `P90D`, workflow tasks computed from `notify: <team>/<role>` (a key of
  PLAN-15's format) and never stored, release requests to a role's holders because rights stay opaque, assignment
  deferred. PLAN-14's listing tool prints names only with `--names`. **Versioning (Q36):** breaking changes to the
  API and the stored format are allowed until 1.0, without migration (owner: "breaking changes until 1.0"); 0.1.0
  does not wait for this epic.

- 2026-12-08 — **Labels and the read-access convention** (WS-07, PLAN-18 to PLAN-20; the owner accepted all seven
  recommendations). The libraries had no search contract: lookups, three hard-wired searches (`holders`, `unbound`,
  `unconfirmed`), `StoreIndex` maps and no way to list a catalog. Decided: (1) a label catalog is an application catalog
  with a `label` block (`applies-to`, `cardinality`); (2) users and administrators set a person's labels, like
  memberships, no right derived; (3) `PersonDirectory extends Finder<PersonEntry.Member, PersonQuery>`, mandatory for
  every provider; (4) an erasure drops labels; (5) an unknown label in a query is refused; (6) the existing searches move
  to `find(<query record>)` now, before 1.0 (the owner: "Why? We are still pre 1.0"), `git-core` and the `StoreIndex`
  substrate excepted; (7) one library index entry for documents with `DocumentQuery` replaces `Deadlines.Entry` and
  `Stages.Entry`. A `LabelResolver` per criterion was dropped: one query per domain type with reusable `LabelCriteria`
  combines labels with memberships, states and deadlines.

- 2026-12-08 — **Plans grilled a second time; 29 decisions written into the specs** (the operator ran `/grill-me`
  again; every recommendation accepted, four amended). Sequencing: PLAN-08 after PLAN-18. A new plan,
  **PLAN-21-binary-content** (WS-02, owner: "a general binary service ... return an Input / OutputStream depending on
  uploads / downloads. So we can move them out of memory everywhere"): bounded streams in `git-core`, `Binaries`
  (upload from an `InputStream` with a declared length, as JGit 7.8.1's `ObjectInserter` needs the length first;
  a `BinaryRef` handle; download as `BinaryContent` with `stream()` and `transferTo(OutputStream)`) in `git-store`,
  `store.binaries.max-size` 16 MiB by default, transforms only in memory up to 1 MiB; PLAN-07's image and PLAN-11's
  attachments use it, and abandoned uploads get no data-protection statement (owner). PLAN-03: writes take
  `(authority, subject)`, an unknown person or a stale directory refuses the write. PLAN-07: initials grow from 2 to
  3, 4, 5, 6 letters when a length is used up (owner), prefilled entries get them; the image is not in the index.
  PLAN-11: attachments as `files/<ulid>.<ext>`, the name in `gdr.files`. PLAN-15: a state may declare a `right` for
  saves; transition ids starting `gdr-` are reserved. PLAN-16: reopen writes `Transition: gdr-reopen`; the four-eyes
  CI check takes `--since`; date-only deadline fields take whole-day offsets in UTC. PLAN-17: a `SaveReceipt`
  replaces `lastCompleted(key)`. PLAN-18/20: no paging, one repository per `find`, the document finder returns key
  and entry. Messaging: references grow with persons, not messages (one branch per recipient; a new collection kind,
  if chosen, is built by PLAN-10), `find(InboxQuery)`, a plain-text body of at most 64 KiB; **fallback when a
  recipient has no address** (owner: "Any -> Mail -> Internal"), configurable in `messaging.fallback`, never after
  a failed delivery, one delivery per channel, reported as `DELIVERED_BY_FALLBACK`; this replaces "no fallback to
  internal" of the first grilling for the no-address case.
- 2026-12-08 — **"Tags", their display attributes, and domain terms above `git-core`** (owner). "Labels" are renamed
  "tags" (`TagCriteria`, `TagCatalog`, the catalog block `tag`, the person field `tags`, the format `gdr-tag`; plan
  file names and queue slugs keep "labels", the queue cannot rename a slug). Every catalog entry gets the standard
  display attributes, optional but modelled: `description` (exists), `color` (`#rrggbb`) and `icon` (a name the
  application maps to its icon set); the libraries check the syntax only (PLAN-18 concept, PLAN-19 `Display` on
  `CatalogEntry`). Naming rule (owner: "at the domain level we should use the domain specific terms, while on the root
  level (git-core) we use it like GitTag"): a naming ADR in PLAN-18 with the domain vocabulary the owner chose,
  "version, finalize from draft": draft, save, *finalize*, *version*; checkpoint stays anchoring's technical term,
  "tag" means WS-07's tags; an application names its process steps (a transition `publish` binds to the mechanism
  `finalize`); "release" (rejected by the owner as Git-flavoured), "checkpoint" (taken, and provisional in meaning),
  "publication" and "edition" were considered. New **PLAN-22-domain-terms** (WS-07, after PLAN-18, before PLAN-03)
  renames release to finalize and version everywhere above `git-core` (`finalizeVersion`, not `finalize`, Sonar
  `java:S1175`; `Version`; mechanism `finalize`; `SAVED_NOT_FINALIZED`), code, configuration, log texts, documents.
  Owner: nothing has been released and no repository is in use, so names, configuration keys and the reference
  layout are all free to change, without alias or shim. Specs staged earlier carry a standing note to read "release"
  as finalize and version.
- 2026-12-08 — **Plans grilled a third time; 15 decisions written into the specs** (the operator ran `/grill-me`;
  every recommendation accepted, Q7 widened by the owner). PLAN-22 runs alone after PLAN-02, PLAN-05 and PLAN-18
  (Q1). PLAN-03: no public save signature takes a pseudonym or `Author`; `GitPersonDirectory` answers its own
  first-login pseudonyms through `pseudonym()` (Q2). PLAN-04: a person value already at the tip may stay, a new one
  must be a current member (Q3). PLAN-15/16: `finalized: true` and the field `finalize`, not `released` (Q4).
  PLAN-21: an upload is kept reachable by a local-only `refs/uploads/<id>` until its save, and draft expiry deletes
  stale ones before its garbage collection (Q5). Inbox: a new readable-key collection kind in `git-store`, keyed
  by the recipient's pseudonym, built by PLAN-10 (Q6). PLAN-19/20: tags are checked against the published catalog
  snapshot, the retire window accepted (Q7). PLAN-11: display name at most 255 characters without control
  characters, `<ext>` from `[a-z0-9]{1,10}` or none (Q8). Superseded text removed from PLAN-11 and PLAN-17; the
  domain-terms note added to every code plan above `git-core` (Q9). **Repository topology** (owner: "I would
  prefer 2 repos per installation ... simplify maintenance"): two repositories by default, `content`
  (configuration, catalogs, documents) and `persons` (person entries, inbox), the latter rotated to remove erased
  data from history; the registry of several repositories stays as an escape hatch for Git-level confidentiality
  and retention; catalogs in `content`; the inbox in `persons`; a third ADR in PLAN-18 designs the rotation, whose
  implementation is a later plan outside this epic (Q10 to Q14). Deadline messages: the library sends none;
  `dueNotifications(since, until)` of `git-messaging-inbox`, sent by the application's scheduler (Q15).

- 2026-12-09 — **PLAN-01 shipped** (six PRs #124 to #130, merge commits `7a24435` to `89445b3`; landings/PLAN-01.md).
  Inline three-layer reading (the leaf was stopped by the operator): Java hunks comment-only, no anchor removed, 68
  requirement ids before and after. Findings are minors and infos, kept in the landing record by the `consolidating`
  profile; nothing appended to a staged plan. Next: PLAN-02 and PLAN-05 (scope 2, disjoint modules). PLAN-18 was held
  until the queued Audit Notary finding was dispositioned (done the same day, next entry).

- 2026-12-09 — **Audit Notary's five requirements are taken** (`audit-notary-ui-extensibility-001`, epic `ui-extensibility`; operator: fold all five, `anyMembership` names the team only with an option `includeSubTeams`). Every cited fact was checked against `main` and holds. Not a defect, so the profile's severity rule did not apply. Folded: PLAN-18 records D14 and writes R1 to R5 into the concept and requirements; PLAN-19 deliverable 6 takes R2 to R5 (6 of 6); PLAN-20 deliverable 5 takes R1 (5 of 6). Expected Surface unchanged in all three: every path was already declared. PLAN-20 asks the owner for the keyword name (Audit Notary uses `x-catalog`). The reply to Audit Notary is not sent yet. The same day, at the operator's word, PLAN-01's minor L3-1 became deliverable 5 of PLAN-06.

- 2026-12-09 — **Audit Notary's R6 and R7 are staged** (`audit-notary-ui-extensibility-002`, revision 2, amended 2026-12-09; operator: stage the plans). Checked against `main`: the link forms, the registry alias, the allowed-signers file and its lack of a path option all exist as described; the line numbers it cites are older (read at `0f7c7f8`, before PLAN-01's documents) and its statements about its own repository are leads. Not foldable: R6 changes the verification of `git-store`, R7 the registry, the link grammar and the rollover across three modules. Staged in WS-06: **PLAN-23** signers scoped by path (4 deliverables; depends on PLAN-03, PLAN-22) and **PLAN-24** logical aliases, path links and rollover (5; depends on PLAN-20, PLAN-23); both put their open design questions to the owner in their first deliverable (the store's reaction to an offending commit; whether the old link form is dropped, the grammar of a nested link, the resolution across a rollover). The rotation note is folded into PLAN-18's third ADR as D15 (expected surface unchanged: adds no file surface).

- 2026-12-09 — **PLAN-05 shipped** (`plan-05-timestamp-leftovers-007`, PR #136, `511858c`; landings/PLAN-05.md). Read on
  three layers by one leaf; no blocker, no major, so under `consolidating` nothing becomes a deliverable and the minors
  (M-1 to M-7) stay in the landing record. One spec premise was stale: only one of the two `TimeStampTokens` branches
  was untested (the PR reported it). Candidate lessons `-001` to `-006`: `-002` promoted (lesson `2026-12-09-17-001`,
  applies to the EasyMock conversions of PLAN-03, PLAN-04, PLAN-06); `-001` and `-005` discarded as recurrences of
  `2026-12-06-20-003` and `2026-12-08-09-005`; `-003`, `-004` and `-006` concern `plan-marshall` components,
  `manage-lessons` refused them here (`wrong_store`), discarded for this epic (text kept in the archive).
  Expected surface: unchanged, no fold.

- 2026-12-09 — **PLAN-02 shipped** (`plan-02-core-leftovers-014`, PR #137, `2f82075`; landings/PLAN-02.md). Read on three
  layers by one leaf, every point of the major re-read. No blocker; **one major (L2-3):** the new FAILED-lookup branches
  of `push`, `resolveRevision`, `worktreeAdd` and `existingBranchStart` have no caller-level test. Under `consolidating`
  it is a deliverable; the orchestrator proposes it as deliverable 6 of PLAN-21 (the only open staged plan with the
  `git-core` surface; five of six taken) and waits for the operator. Two spec premises were stale: no caller of
  `GitIdentity` exists outside `git-core`, and the dotless-i item was a documented limit, not a fix (its test passes at
  the base). The minors (L1-1, L1-2, L2-4, L2-5, L3-6, L3-9, L3-11, L3-13) stay in the landing record. Candidate
  lessons `-001` to `-005` promoted (`2026-12-09-20-001` to `-005`; `-005` is for the holder tests of PLAN-03, PLAN-04
  and PLAN-06); `-006` to `-013` concern `plan-marshall` components and are discarded for this epic (`wrong_store`).
  Expected surface: unchanged, no fold.

- 2026-12-10 — **L2-3 is PLAN-21 deliverable 6** (operator: append). One caller test each for `push`,
  `resolveRevision`, the `worktreeAdd` start point and `existingBranchStart`. PLAN-21 now holds six of six, so it takes
  no further fix. No new surface path (`git-core/src/test/...` was declared). The tests arrive with PLAN-21, after
  PLAN-17; the small test-only plan that could have used the free slot is not staged.

- 2026-12-10 — **The eleven plugin lessons are sent** (operator: send the lessons). Filed as `candidate-lesson` messages
  `libraries-iteration-2-001` to `-011` in the inbox of plan-marshall's `lessons-routing` epic and landed there as
  `cuioss/plan-marshall` PR #2128 (`255e9eb02`). `-001` to `-008` are PLAN-02's `-006` to `-013`; `-009` to `-011`
  are PLAN-05's `-003`, `-004`, `-006`. The Watch on their routing is retired.

- 2026-12-10 — **The reply to Audit Notary is delivered** (operator: the CLA is optional, merge). `cuioss/Audit-Notary`
  PR #132 went through the merge queue (`0aa2799`) with `license/cla` still pending, unsigned. The Watch on the reply
  is retired. Audit Notary's rollover ADR still waits on PLAN-24's deliverable 1.

- 2026-12-10 — **PLAN-18 shipped** (`plan-18-tags-concept-011`, PR #140, `6987ebe`; landings/PLAN-18.md). Documents
  only: ADR-0010 to -0013, the tag concept, GDR-GEN-6 to 8, STORE-22 to 25, DIR-9 to 15, FORMS-10 to 12. Read on three
  layers by one leaf: no blocker, **two majors**, both open decisions no document records (a stored person tag whose
  catalog cannot be read; how the rewritten catalog history passes signature verification). Candidate lessons 001 and
  003 promoted (`2026-12-10-13-001`, `-002`), 002 already covered, 004 to 010 concern `plan-marshall`.
- 2026-12-10 — **Specs corrected to the landed requirements** (same landing). PLAN-22: deliverable 4, the `git-core`
  type renames of ADR-0011 (owner, 2026-12-09), replaces "`git-core` is not touched"; surface widened by nine entries.
  PLAN-19 and PLAN-20: "Inbound from PLAN-18's landing" sections.
- 2026-12-10 — **PLAN-22 emitted** (operator: analyze, land and emit). Alone, as the owner decided; the only staged plan
  whose dependencies are met. Not recorded as launched until the operator confirms the start.

- 2026-12-11 — **PLAN-22 shipped** (`plan-22-domain-terms-012`, PRs #144, #145, #146, `f1f090e`; landings/PLAN-22.md).
  Delivered in three PRs after CodeRabbit refused the one PR (#143) as too large. Read on three layers by one leaf: no
  blocker, no lost test, one major which is the owner's own narrowing of GDR-GEN-6's "publish" rule. Minors stay in the
  record. Candidate lesson 005 was already on file; the other ten concern `plan-marshall`. PLAN-07, PLAN-11 and PLAN-21
  carry a note on the new `git-core` names. The Watch on `-Ppre-commit` rewrites is retired: none on `f1f090e`.
- 2026-12-11 — **PLAN-03 and PLAN-08 emitted** (operator: analyze, land and emit). Both admitted: dependencies shipped,
  nothing in flight, one shared file (`AGENTS.md`). Not recorded as launched until the operator confirms.

- 2026-12-11 — **PLAN-08 shipped** (`plan-08-messaging-concept-038`, PR #148, `bd72886`; landings/PLAN-08.md). No
  blocker; ten open design points routed as inbound notes to PLAN-09 and PLAN-10. 37 candidate lessons: the project
  ones consolidated into `2026-12-11-15-001` to `-003`, 16 concern `plan-marshall`. ADR-0014 holds D17 to D24 that the
  owner did not decide. Nothing emitted: every staged plan waits on PLAN-03 (running) or later.

- 2026-12-13 — **PLAN-03 shipped** (`plan-03-store-leftovers-044`, PR #150, `fa93308`; landings/PLAN-03.md). No
  blocker; the author cannot be chosen through draft, save or finalize. One owner question (first-login pseudonym held in
  memory, routed to PLAN-06), one owner confirmation (the new requirement lines), minors in the record. Inbox 44 drained;
  the project lessons consolidated into `2026-12-13-13-001` and `-002`; 32 candidates concern `plan-marshall`.
  **PLAN-04 and PLAN-06 emitted** (operator: analyze, land and emit); both admitted: PLAN-03 shipped, nothing in flight,
  one shared file (`AGENTS.md`). PLAN-23 waits: it overlaps PLAN-06 on `PersonDirectory.java`, and the scope is 2. Not
  recorded as launched until the operator says so.

- 2026-12-13 — **PLAN-04 and PLAN-06 running** (operator: both are running; ids `forms-leftovers` and
  `directory-leftovers`). **PLAN-25 staged** (operator: all as proposed): the six `git-core` change requests of
  PLAN-PV-10 as one plan, WS-02, `Depends on: PLAN-22`, claims 0 to 5 corroborated at `9f9acab`, skills allowed. Not
  emitted: the scope is full, and it overlaps PLAN-04 and PLAN-06 only through callers it adapts, and PLAN-21 on
  `git-core`.
- 2026-12-13 — **`verify -Ppre-commit` stays the gate** (owner: "That is the whole idea. keep it. If it is omitted
  somewhere document in order not to omit it"). The two profile keys are set in `.plan/marshal.json`; the resolver does
  not use them yet (plan-marshall defect, see Open Defects). Documented where the gate is omitted: the rule "run
  `verify -Ppre-commit` explicitly as the last task, commit what it rewrites, record the run" in the specs of PLAN-07,
  09, 10, 11, 14, 15, 16, 17, 19, 20, 21, 23, 24 and 25 (not PLAN-04 and PLAN-06: already running), and in `CLAUDE.md`
  of the repository (a separate PR).
- 2026-12-14 — **PLAN-04 shipped** (`forms-leftovers`, PR #155, `2558a25f`; landings/PLAN-04.md). One read-only leaf
  read the 51 files: no blocker, the five deliverables are met, four with residuals. The person check is decided from
  the attempt's own tip and names no pseudonym. Two majors: the check is tested on a submit save only (PLAN-15 gets
  deliverable 6: the other paths, and a test that cannot fail removed), and GDR-FORMS-13 goes beyond the owner's Q3
  (owner question, Watch). The landing's "`TestPersons` may conflict with PLAN-06" is refuted: the class is
  package-private test code of `git-forms`. Twenty-three candidate lessons consolidated into three
  (`2026-12-14-09-001` to `-003`); 22 concern `plan-marshall`. Not emitted: PLAN-23 and PLAN-25 are admitted but
  overlap the live PLAN-06 worktree by 13 and 15 files; the operator decides.
- 2026-12-14 — **Branches and worktrees cleaned** (operator): 13 local branches whose pull requests are merged and
  `feature/plan-22-domain-terms` (closed #143, work landed in #144 to #146) deleted; kept the ledger worktree and the
  running `feature/directory-leftovers` (PR #156).
- 2026-12-14 — **PLAN-06 shipped** (`directory-leftovers`, PR #156, `1518243b`; landings/PLAN-06.md). One read-only leaf
  read the 63 files: no blocker defect; the five deliverables are met (one modified: the catalog check needed a public
  `SaveStep.Refusal(StoreOutcome)` the spec did not declare). Three things go beyond the spec and the owner's word: the
  four public `SaveStep.Attempt` views (the landing says the operator did not answer), the same-tree no-commit rule as a
  new line of GDR-STORE-3 ("approved by the owner" in the PR body, not in the ledger), and a `git-testing` flake fix.
  A BOM inconsistency in `PersonYaml` and three catalog-check test gaps stay in the record for PLAN-07. PLAN-17 got an
  inbound note (the commit write path still throws the raw `ArrayIndexOutOfBoundsException`). Seventeen candidate
  lessons: six consolidated into `2026-12-14-13-001` and `-002`, one is an owner decision (`SimplifyTestThrows`, Open
  Defects), ten concern `plan-marshall` (97 owed in total). The gate ran with `-Ppre-commit` (its rewrites are in
  candidate 007). The plan's `review-gate` is clean; the operator waived the re-fire of three review steps.
- 2026-12-14 — **Descriptors as contracts** (the operator's ingestion finding, `data-contracts-ingestion-2026-12-14-001`,
  read at `ea18209`; spot-checked: the unknown-key divergences hold, its line numbers have moved). Routed as inbound notes
  to the plans that build the area, no deliverable added (PLAN-15 and PLAN-16 are full): D2, D3, D4 to PLAN-14, D1, D5 and
  the `kinds.yaml` `x-` question (D10, for Audit Notary's PLAN-03) to PLAN-15, D8 to PLAN-16, D9 to PLAN-07. D6 (advisory
  schema compatibility report) and D7 (personal-data keyword, a data-protection decision of the owner) fit no staged plan:
  Watch. D10 owes an answer to `ui-extensibility`'s inbox in `cuioss/Audit-Notary` (operator).
- 2026-12-15 — **PLAN-23 shipped** (`signers-scoped-by-path`, PR #161, `c4fcfe23`; landings/PLAN-23.md). One read-only leaf
  read the 53 files: no blocker, two majors in `BranchHold` (the whole history is re-verified on every fetch and save
  attempt while a branch is held; the merge-restore rules are a copy of `git-core`'s merge in `git-store`, against the
  owner's repository pattern). Both became deliverable 6 of the staged **PLAN-24** (`consolidating`: the only open staged
  plan that touches the store with room under the cap). The build goes beyond the spec: it holds and moves the clone's
  branch, refuses writes onto it, stops checkpoints, holds a commit above 16 MiB and refuses the store's own push of a
  commit it would hold (owner decisions q3, q6, q10 cover the first parts, not the push refusal); anchor keys take no
  paths (the spec said "unchanged"). `StoreWriter.fetchPeriodically` and `anchorPeriodically` moved to the new
  `StoreSchedules`, a breaking change no deliverable asked for. Nine candidate lessons: four consolidated into
  `2026-12-15-13-001` and `-002` (`git-store`), five concern `plan-marshall` (102 owed in total; all sent 2026-12-16). The gate ran with
  `-Ppre-commit` (3495 tests, no source rewritten, per the PR test plan). PLAN-17 and PLAN-23 were emitted together on
  the operator's word with a predicted overlap of weight 4; measured 25 files, and a trial merge of PLAN-17's branch onto
  `c4fcfe23` conflicts in 9 files (7 sources): PLAN-17 must merge `main`.
- 2026-12-16 — **PLAN-17 shipped** (PR #163, `491e90ec`; landings/PLAN-17.md). The owner parked PLAN-17 on 2026-12-15 (PR #162
  open, closed unmerged now); a plan `callback-failure-policy-rework`, handed off outside the ledger, rebuilt it on one
  shared reader in `git-core` (`RepositoryReader`, `CommitParsing` deleted) and reported through an inbox message of kind
  `finding` (no landing, no facts: tokens, effort and steps unknown). The row went `staged` to `shipped` in one step, on
  the operator's own word given in the other session; it never passed `launched` or `running`. One read-only leaf read the
  106 files: no blocker. D2 (directory fails closed), D3 (schedules seen), D4 (`SaveReceipt`, per-subscription delivery)
  and D6 trace to tests that can fail. D1 is per **document**, not per source (owner 2026-12-14): a refresh that throws
  publishes nothing and k new failing documents cost k operations each throwing to an unrelated caller (L3-1), and a
  recorded document is skipped while its blob ids are unchanged, so a transient failure stays until the content changes
  (L3-2, the narrative's accepted limit 4); the spec was never reconciled (L1-3). Those three majors are **not staged**:
  the operator decided on 2026-12-16 (Watches: deliverable 6 of PLAN-11). A lock order between a subscription lock and the index lock is an unverified lead.
  Open: CodeRabbit's `AnchorSchedule` Javadoc point is true (`cancel()` is still needed after a failed periodic run); the
  residual raw reads (`KindConfiguration`, `OutputCheck`, `GitNotes` tree, `InCoreMerger.merge`) keep the owner's
  repository pattern only partly met. Corpus re-grounded at `491e90ec` (28 claims; PLAN-24's index hypothesis and
  PLAN-25's "only inside `InCoreMerger`" are contradicted and carry inbound notes; PLAN-11, 14, 15, 16 forward claims
  stay unverifiable). PLAN-21 and PLAN-25 are admitted; PLAN-21 first (it unblocks PLAN-07 and PLAN-11), PLAN-25 after it
  (six shared `git-core` entries).
- 2026-12-16 — **102 plugin candidate lessons are sent** (operator: send all, remove locally, correct inbox, pull first;
  handle-open item 14, proposal 2). Filed as `candidate-lesson` messages `libraries-iteration-2-013` to `-114` in the
  inbox of plan-marshall's `lessons-routing` epic (`cuioss/plan-marshall`, pulled to `428acb91c` first; written into its
  ledger worktree, **not committed or landed there**: its own `land` carries them, as for the eleven of 2026-12-10).
  The 102 source messages (PLAN-18 -004..-010, PLAN-22, PLAN-08, PLAN-03, PLAN-04, PLAN-06, PLAN-23 as listed in the
  anchor of 2026-12-16) are removed from `inbox/archive/` here. Mapping: `.plan/temp/lessons-send/mapping.txt`.
- 2026-12-16 — **PLAN-02's L1-3 question retired** (handle-open item 13, orchestrator on the operator's word): `general.adoc:78` (permanent refusal ends at once) and the `LEASE_REFUSED` row (a recognised lost race, `failed to update ref` included, is retried) do not contradict; the requirement text stays.
- 2026-12-16 — **`throws Exception` on a test method is allowed** (operator, handle-open item 2; closes the Open Defect on the
  `SimplifyTestThrows` recipe). The flag was thin: one CodeRabbit comment in five PRs (`CatalogCheckTest:238` on #156),
  none on #161 or #163, Sonar silent; the test sources hold 1,231 such clauses in 102 files, no broad `catch`, no broad
  `throw new`. The recipe and the build stay. At the operator's word the orchestrator made the one change itself, outside
  the plans: `AGENTS.md`, "No broad catch or throw", three lines (PR #164, `93e48158`, label `skip-bot-review`, landed
  through the merge queue; `build / conclusion` green, the bot checks skipped).

- 2026-12-17 — **The five plan-marshall lessons of PLAN-21 are sent** (operator): `binary-content-streaming-001`, `-002`, `-003`, `-006`, `-007` filed as `candidate-lesson` messages `libraries-iteration-2-115` to `-119` in the inbox of plan-marshall's `lessons-routing` epic (pulled first; written into its ledger worktree, **not committed or landed there**), and removed from `inbox/archive/` here.
- 2026-12-17 — **PLAN-21's three owner matters are decided** (operator, handle-open): the rewrite of GDR-STORE-21 is confirmed; the two stale `UNREACHABLE` sentences (`doc/requirements/git-store.adoc:47`, `git-store/doc/design.adoc:449`) are reworded by PR #167 (`b44142cf`, merged on the operator's word); ADR 0015's two open questions (the index and the `git-forms` restore read every file whole at 16 MiB, JGit 7.8.1 rebuilds delta-stored binaries in memory) are accepted as documented limits until a plan needs them.
- 2026-12-17 — **PLAN-21 shipped** (`binary-content`, PR #166, `e5e2b92c`, delivered by the plan `binary-content-streaming`;
  landings/PLAN-21.md). One read-only three-layer leaf, every `checked` point re-read at the line: no blocker, no major;
  twelve minors stay in the record (`profile consolidating`): a re-read of an ended stream in the pack writer, an unchecked
  JGit exception past `RepositoryReader` on a racing duplicate upload, a rebuild of a delta-stored blob before the size is
  asked, an upload read under the maintenance lock, refused content stored until the next expiry, a persistent
  `core.bigFileThreshold` write at every writer open, `NOT_FOUND` for a missing `PutBlob` blob, a test that covers
  "a collection between upload and save keeps the blob" through a draft only. **Beyond the spec:** save and finalize copy
  by blob id and the 16 MiB read bound of finalize is gone, which rewrites the requirement GDR-STORE-21; the operator
  chose the `Binaries` facade (Sonar S6539) and the retirement of an upload handle after a `FAILED` or `UNREACHABLE`
  push. Inbound notes: PLAN-07, PLAN-11, PLAN-25 (the next `GDR-CORE` number is 17). Candidate lessons: two promoted
  (`2026-12-17-13-001`, `-002`), five sent to plan-marshall (2026-12-17). Sonar re-read is undecidable for a merged pull request; the
  lane's `0` is not re-verified.

- 2026-12-20 — **A plan run lands its own pull request without asking** (owner: "It must not ask prior merging. it
  should run autonomously untli landed. it should only pause for real issue"). Written into `AGENTS.md`, Git Workflow
  steps 5 and 6, by PR #171 (`9b319b08`), with the review gate required on the enqueued head (CodeRabbit). A change of
  `release.current-version` stays excluded. The same PR added the Sonar provider block to `.plan/marshal.json`, without
  which the runbook lane merged without reading open findings. CodeRabbit was rate-limited on the last push (`b62bf827`,
  its own three points); `review-gate` allowed the merge. `review-gate` counted 0 body findings although the review body
  held an "Architecture Findings" entry: a plan-marshall gap, not yet filed.
- 2026-12-21 — **PLAN-07 shipped** (`directory-contacts`, PR #174, `0e1620d9`, delivered by the plan
  `plan-07-directory-contacts` on Sonnet 5.5; landings/PLAN-07.md). One read-only three-layer leaf, every `checked`
  point re-read at the line: no blocker, no major; the minors stay in the record (`profile consolidating`). Six spec
  deliverables plus the lane's quality gate; deliverable 4 is `shipped-modified` by the owner's decisions of 2026-12-20
  (a JPEG keeps a rebuilt Exif block with the orientation only and its colour segments, loses the JFIF thumbnail).
  **Beyond the spec** (Watch "PLAN-07 went beyond its spec"): the `PersonEntry.Member` record grew from 3 to 6
  components, `StoreWriter.discardDraft` is new public API, two `@SuppressWarnings("java:S107")` are new, and the
  requirement GDR-DIR-17 still says "losslessly". The two Watches "retire when PLAN-07 ships" (refusal order; `pseudonym()`
  refused without an entry) are delivered and closed below. Review: CodeRabbit eight reviews and the owner's eleven
  replies; `review-gate` after the merge reads `merge_allowed: false` (`required_review_missing`, no head to classify) and
  the Sonar re-read is undecidable for a merged pull request, so the lane's 0 is not re-verified. The landing was
  complete (`landing-check` `complete: true`): the PLAN-05 defect did not recur. Candidate lessons: two promoted
  (`2026-12-21-14-001`, `-002`); nine plan-marshall subjects and the `review-gate` gap were **sent to plan-marshall the
  same day on the operator's word** as `libraries-iteration-2-120` to `-129` in its `lessons-routing` inbox (its ledger
  worktree was moved onto `origin/main` `4f3923829` first; written there, not committed or landed: its own `land`
  carries them). Their subjects: (review rounds that do not converge; outline without the test files; scope check against ledger attribution; the quality
  gate's evidence and profile; invented flags; the build-server long-poll log flood; the `verification_owed` tail;
  join keys at the dispatch boundary; a stale `end_time` and no build rows). Inbox: the eleven candidates, landing 012,
  `pm-mcp-core-providers-001` and the six `rb-pv-10` duplicates (`--as-name ….dup1.md`) are archived; the queue is empty.
- 2026-12-21 — **The `0e1620d9` verdicts of the spec corpus** (cleanup): 24 claims in 8 specs re-grounded at `0e1620d9`
  against the diff `e5e2b92c..0e1620d9`. No verdict changed; the evidence was re-read for the claims on files PLAN-07
  touched (PLAN-11 claim 1 `PersonSave.java:62-63,669` with the image file beside it; PLAN-16 `finalizeVersion` at
  `StoreWriter.java:596`; PLAN-19 `holders`/`unbound`/`unconfirmed` now at `GitPersonDirectory.java:1024,1131,1978`,
  `Catalogs` read methods `resolve` 464 and `entry` 487; PLAN-26 `CatalogEntry` and the missing `tags`).
- 2026-12-21 — **PLAN-25 gets a seventh deliverable; the next iterations run on Fable** (operator: "make it seventh. For the
  next iterations we use fable"). (1) The pm-mcp-core request `pm-mcp-core-providers-001` (an optional `@Nullable CredentialsProvider`
  on `GitFetchCommitInput`, `https` only, to the host of its URL, no trace in a log line or `toString`) became **deliverable 7 of
  PLAN-25** through `corpus append-deliverable` (surface +3 files of `git-core`, all inside the declared surface; PLAN-25 is 7 of 7,
  past the scope-bloat guide of about six on the operator's word, rationale: the same module, the same files, one small change).
  PLAN-25 still waits for PLAN-27. (2) **Model:** the plans after PLAN-27 run on Fable 5.2 with the short runbook
  `.plan/temp/implement-spec.md`, one session each, exclusive; nothing is emitted while another plan runs. PLAN-27's landing
  analysis (Residue) tells what the short runbook missed before the next plan starts, and the usage is read as before and after
  (baseline for PLAN-27: Fable 0, weekly 29%).
- 2026-12-22 — **PLAN-27 shipped; the Fable trial read** (`jgit-8-java-25`, #184 `205f1162` and #186 `5d8910dc`, delivered by the
  runbook-lane session `rb-27-jgit-8-java-25`, model `claude-fable-5-2`, effort `high`, landings/PLAN-27.md). Five of five
  deliverables; the plan landed in two pull requests because CodeRabbit refused 149 files; one run, about 5.5 hours of wall
  time, one question to the operator (84 Sonar findings on unused variables: fix with `_`). The three-layer reading by one
  read-only leaf found no blocker and no major: the guard, the `files` format and the commit-graph fix hold by reading, two
  minors remain in `git-store` (`BranchHold.refused` leaks its merger on a tip JGit cannot parse; `ReferenceUpdates.run`
  keeps the update conversion twice): the first is fixed by a Fable follow-up, pull request #191 (open, 2026-12-22; it also
  strips the JGit 7.8 history from the documents), the second stays in PLAN-24 deliverable 6, which already moves that code. Two spec
  premises were false and the lane corrected them (`maven.compiler.release` does not set the target; the parent was 1.8.0).
  **Verdict on the short runbook and the trial:** it carried a whole plan alone to landed with one operator question, and
  the lane's own Residue names what it missed (a Sonar gate that fails on coverage of new code with 0 open findings; a
  review gate that does not count review-body findings; a build timeout from `resolve` below the quality-gate build; no
  tool to read a Release run). Those four are now in the project skill **`/land-spec`** (`.claude/skills/land-spec/SKILL.md`, pull
  request #192, merged 2026-12-22 as `8e2603ba` on the operator's word), the successor of `.plan/temp/implement-spec.md`; the next Fable run starts
  from it. **Usage:** Fable 14 %, weekly 29 % to 36 %; the token counting
  changed in the night and counts half afterwards, so the cost of this run is not comparable; the next Fable run is read
  under the new counting and is the first usable figure.

- 2026-12-23 — **handle-open: two items decided by the orchestrator** (threshold 90, the knob).
  (1) *The `quality-gate` defect is retired* (confidence 96): `architecture resolve --command quality-gate` answers
  `verify -Ppre-commit` for the root module, `git-core`, `git-store`, `git-forms` and `git-directory` (run 2026-12-23 at
  `9ec6ac77`); `_needs_profile_enrichment` of plan-marshall 0.1.2313 compares the executables through
  `_without_canonical_suffix`, the cause found on 2026-12-13. The owner's decision of 2026-12-13 stays. Follow-ups, not
  done: the paragraph in `CLAUDE.md` (:36-43) that says the command resolves to plain `verify` (a repository change, on the
  operator's word), and the matching sentence in the staged specs (at the next `cleanup`; harmless until then).
  (2) *The Audit Notary read owed by PLAN-07 is done* (confidence 94), at `cuioss/Audit-Notary` `82b73a8`: no caller writes
  between `login` and `create`/`bind`. The application uses `git-core` and `git-store` for reading only
  (`RepositoryService.java:13-18,42`), has no person directory yet (`SessionResource.java`), and AUN-DIR-2
  (`doc/specification/directory.adoc:46-48`) and `authentication-and-identity.adoc` refuse every other request until the
  entry is saved. No follow-up.
- 2026-12-23 — **handle-open, second part** (operator: item 1 "1"; for the rest "decide all, where you are at least 70%
  confident", so this part ran at threshold 70). Read at `9ec6ac77`.
  (3) *The id of a kind never changes once a document is saved under it* (operator). It is stored in every document
  (`gdr.kind`) and in every document link (`TypedLink.DocumentLink`). Deliverable 7 of PLAN-16 writes it into GDR-FORMS-15,
  the usage guide and the Javadoc. No former ids.
  (4) *D2, the prefix `gdr-` is reserved in schemas* (orchestrator, 85): an unknown `gdr-` keyword or format is `MALFORMED`.
  Today a misspelt one is ignored, and with `gdr-person` that drops the membership check. Deliverable 7 of PLAN-16.
  (5) *D10, `kinds.yaml` accepts and ignores `x-` keys* (orchestrator, 85), as the workflow file does since PLAN-15; other
  unknown keys stay refused (`KindConfiguration.java:505-515`). Deliverable 7 of PLAN-16; the answer is in the carry note.
  (6) *D3, D4 and D6 are not built in this epic* (orchestrator, 75): `VerifyConfiguration`, `--validate` and the schema
  compatibility report are new tools, no plan has room and no consumer waits for them; kept in `owner-register.md`.
  (7) *`RepositoryReader.history` keeps the commit-time order* (orchestrator, 88). JGit 8.0.0 `TopoSortGenerator` reads the
  whole ancestry in its constructor (read with `javap`), so every bounded read of `Deadlines` and `TransitionContext`
  (:288, :372) would cost the full history; library-written histories are linear, where both orders agree. It would not
  remove the walk of `ListDocuments` either, which reads all entries of a collection in one pass.
  (8) *The search fold stays* (orchestrator, 78): it over-matches Indic and Thai names, never misses one, and the design states
  that every mark is dropped. Reopen when an installation holds such names.
  (9) *`Rfc3161ObtainTest` flake* (orchestrator, 92): deliverable 5 of PLAN-28 copies the record list in the four
  `git-timestamp` tests.
  (10) *`ConcurrentWritersTest` flake: no plan* (orchestrator, 75): none of the 14 failed Maven builds in CI from 2026-12-09
  to 2026-12-23 names it, and the cause is unknown. At the next failure keep the log verbatim and stage the fix then.
  (11) *Rotation signatures and the JGit lock-directory race stay Watches without a plan* (orchestrator, 85 and 80): ADR-0012:145
  accepts the loss of the signatures and GDR-GEN-8 leaves the check to the operator until the rotation plan; the race was
  never reproduced.
  (12) *Incomplete landing records* (orchestrator, 80): plan-marshall's to fix (0.1.2313 does not know
  `actionable-findings-layout`); the reconciliation by hand stays.
  (13) *The carry note for Audit Notary is complete* (orchestrator, 95): D10 added, line numbers re-read at `82b73a8`. The
  operator carries it.
  (14) *D7, the keyword for personal data, is built in this epic* (operator: "add it to this epic"): new plan **PLAN-29**
  (`personal-data-in-schemas`, WS-05, five deliverables, after PLAN-16 and PLAN-20). The operator accepted
  all four recommendations on 2026-12-23, so its run asks nothing first: the library only finds marked fields and the
  application clears them with an ordinary save; the name field may be marked; the search is not limited to one person;
  a schema without a mark means "not stated".
- 2026-12-23 — **The right of a state covers the draft** (operator, "Ask for drafts too"): a transition, `complete` and
  `reopen` ask the right of the state also when the call has no edits but would save changed content from the caller's
  draft. This widens the answer given to the run of PLAN-15 the same day (calls with edits only). Deliverable 8 of PLAN-16.
- 2026-12-23 — **#213 merges with the matching sentence of the `land-spec` skill** (operator, "Fix both and merge").

- 2026-12-24 — **Four owner questions answered** (operator: "accept all", the recommendations of 2026-12-23).
  (1) A transition a `distinct-from` names is refused when it changes nothing, so nobody signs off unrecorded; PLAN-29
  deliverable 6. (2) A call of `git-forms` writes only the files of its own document or entry; new PLAN-30. (3) `field` and
  `met-by` of a deadline take a JSON Pointer; PLAN-30. (4) An index stays at its last published state while a contributor
  keeps throwing and every operation moves that source; `usage.adoc` says so with PLAN-10 deliverable 5 (F5).
- 2026-12-24 — **Three answers after PLAN-20's landing** (operator, question tool). (1) Tags are read also from a document that
  no longer matches its schema, from the structure of the schema; a tag search fails only for a document that cannot be
  decoded (landings/PLAN-20.md M2). Deliverable 7 of PLAN-29: above the cap of six, because its lookup of marked fields is the
  same mechanism. (2) A `gdr-personal` mark on a deadline field or a tag field is refused at load; the name field may be
  marked. PLAN-29, owner decision 6. (3) PLAN-10 and PLAN-29 are emitted together although they share `AGENTS.md`,
  `doc/README.adoc` and possibly `doc/requirements/general.adoc`; they share no code.
- 2026-12-24 — **PLAN-24 is split** (operator, question tool): its deliverables 6 (`BranchHold`, `InCoreMerger`) and 7 (ignored
  listed paths) are the new **PLAN-31** (`held-branches-and-applied-drafts`, WS-06), with the applied-draft fault of PLAN-29's run
  and the statements PLAN-10's landing found false (landings/PLAN-10.md m1 to m5). So that both can run at the same time, PLAN-30
  stays in `git-forms`, and `git-store` and `git-core` are PLAN-31's. PLAN-24 runs after both.
- 2026-12-24 — **Two rules of PLAN-29's run stand unless the owner objects** (orchestrator, from the decision of 2026-12-24 that
  nobody signs off unrecorded): a call of a transition a `distinct-from` names that is repeated after a lost answer is
  refused as `NOTHING_RECORDED`, and a `distinct-from` that names an `intermediate-save` transition is `MALFORMED` at load.
- 2026-12-24 — **Java 27 leaves the CI matrix for now** (operator: "move it out of the matrix, but add a task to the orchestrator to
  enable it again, test on saturday"): pull request #228. JDK 27 cannot be installed while `api.adoptium.net` is offline during a
  security incident. **PLAN-32** (`java-27-back-in-the-matrix`, WS-06) tests on Saturday, 2026-12-26, and restores it. Until then
  "CI on Java 25 and 27" in a "Done when" reads as Java 25; GDR-GEN-2 stays.
- 2026-12-25 — **Java 27 stays in the CI matrix; #228 is closed unmerged and PLAN-32 is retired** (operator: "close and retire as
  proposed"). The Adoptium API is back and `build (27)` of #227 passed on 2026-12-25. "CI on Java 25 and 27" in a "Done when" applies as
  written; the entry above is void.
- 2026-12-25 — **The quality report (#230 `9742172c`) is taken into this epic** (operator, question tool). The option chosen is "PLAN-24
  plus PLAN-33", with the words "and update the quality report if done". New workstream WS-08: **PLAN-33** (working trees, beside
  PLAN-24), then **PLAN-34** (versions and four-eyes) and **PLAN-35** (one bad input stops nobody), which follow PLAN-24 one after the other.
  Each plan marks the findings it fixed in the report with a line `*Fixed:*`.
- 2026-12-25 — **A tag is a version only when it points at the version commit on `main`** (operator, question tool: "Yes, only on main").
  Every other version tag is ignored by the four-eyes rule, and the check for CI reports it and fails. PLAN-34 deliverable 1.
- 2026-12-25 — **The 95 medium findings are planned after the high ones** (operator, question tool), grouped by cause; a low one is fixed only
  where a plan rewrites the same place. The report's other questions to the owner are asked by the plan that needs them.

- 2026-12-25 — **handle-open: eleven items decided by the orchestrator** (threshold 70; the operator set the knob
  `orchestrator.decision_confidence_threshold` from 90 to 70). PLAN-38 runs since 2026-12-25 (lane
  `rb-38-transport-holds-its-claims`); in flight 2 of scope 2. Read at `ba4dcea8`.
  (1) to (4) *The four defects owned by a plan stay open* (95): the rows read PLAN-34 `running`, PLAN-35 and PLAN-37 `staged`;
  each defect is retired by the landing of its plan.
  (5) *The medium findings without a plan stay open* (80): PLAN-38 carries ten of 95. The figure 85 is a count of the lines
  `*Severity:* medium` and does not subtract a medium finding PLAN-34 or PLAN-35 fixes on the way. Follow-up: the next
  group is staged on the operator's word when a slot is free; a `git-core` group never beside PLAN-38 or PLAN-35.
  (6) *The landing-record gaps stay open* (85): `review-gate` answered 0 body findings for #236, #242 and #243 today where
  the runs handled 13 and 3; plan-marshall's to fix, reconciled by hand until then.
  (7) *The line "Closed by #227 … #229" holds nothing open* (80); `compact` names no relocation candidate, so it stays where
  it is until a `cleanup` moves it.
  (8) *`ConcurrentWritersTest` stays a watch* (75): the landings of PLAN-33, PLAN-24 and PLAN-36 report no failure of it.
  (9) *The signatures of the moved catalog history stay a watch* (85): the rotation plan is outside this epic.
  (10) *The JGit lock-directory race stays a watch* (85): not reproduced, no plan touches the draft references.
  (11) *The rows of CORE-A-7 and CORE-A-8 in `doc/quality-report/README.adoc` (:254, :275) are marked after PLAN-34 and
  PLAN-38 have landed* (85). Follow-up named: one line in the next quality-report plan staged after both; not staged here.
  (12) *The usage sentence on a half-removed linked tree is a minor* (operator, 2026-12-25: "1"; landings/PLAN-36.md m3): the
  behaviour stays, the sentence `git-core/doc/usage.adoc:510-512` is corrected. Follow-up named: one line in the plan for the
  eight medium findings of `git-core-worktrees.adoc`, when it is staged; not staged here.
  (13) *The two leftover worktrees are removed* (operator, 2026-12-25: "2"): `claude-md-quality-gate` (#213 merged, clean)
  and `callback-failure-policy` (#162 closed unmerged, superseded by #163), the latter with its uncommitted changes to
  `git-forms/doc/usage.adoc` and `extending.adoc` (11 lines added, 8 removed), which are gone. Both local branches stay, and
  `origin/feature/callback-failure-policy` holds the 34 commits. No follow-up.
  (14) *Confirmation note 7 is written; nothing is owed* (operator, 2026-12-25: "2", search; then orchestrator, 90). It is the
  follow-up of handle-open item 7 of 2026-12-16: the source line of GDR-STORE-13 takes the confirmation date. It does, at
  `doc/requirements/git-store.adoc:186` (#179, `0a892a79`). The four other notes of that run are written too: GDR-STORE-3
  (`git-store.adoc:59`), GDR-STORE-26 (`:411`), ADR-0014 (`:130`) and the person fields (`git-forms/doc/design.adoc:2572`).
  (15) *The carry note for Audit Notary is carried* (operator, 2026-12-25: "3"). The watch is closed on the operator's word;
  the breaking changes shipped since 2026-12-16 (PLAN-24: links in a path form, aliases with a path, the rollover, `--path`)
  were never in the note and are named here only. No follow-up.
  All four items put to the operator are answered; none is left open.
- **2026-12-26 — the two majors of the merged PLAN-34 go into PLAN-37** (operator, question tool: "Both into PLAN-37").
  The leaf rates every point of #249 minor; the orchestrator rates two major and put them to the operator: a save commit can
  count as a version before `main` exists (landings/PLAN-34.md M1), and `VerifyFourEyes` cannot pass after a rollover within one
  repository (M2). They are deliverables 4 and 5 of PLAN-37 (five of six). The test arm of PLAN-38 that cannot fail
  (landings/PLAN-38.md m1) stays a minor: another test covers its case.
- **2026-12-26 — the two majors of the merged PLAN-40 get a fix plan of their own** (question tool: "New fix plan for
  both"): PLAN-42. PLAN-41 was staged by the orchestrator to fill a free slot on the operator's request to emit.
- **2026-12-26 — the two majors of the merged PLAN-37 get a fix plan after PLAN-35** (question tool: "Fix plan, after PLAN-35"):
  PLAN-43. **PLAN-35 is split and its larger part emitted beside PLAN-41 and PLAN-42** (question tool: "Split it, emit the rest
  now"): the part of `git-directory` is PLAN-44; the overlap in shared documents is accepted.
- **2026-12-26 — PLAN-44 no longer waits for PLAN-35** (orchestrator, routine sequencing): the operator's answer made it wait for
  PLAN-41 alone; the second dependency was the orchestrator's own and is settled by leaving two files of the report to PLAN-43.
- **2026-12-26 — PLAN-43 runs beside PLAN-44, and a plan for SEC-A-1 and SEC-A-2 is staged** (question tool: "Emit with the overlap",
  "Stage it"). PLAN-35 was set to `shipped` on its merge alone, before its analysis, so that PLAN-43 could start.
- **2026-12-27 — the two majors of the merged PLAN-35 get a fix plan after PLAN-43; the change of name and memberships gets a plan after
  PLAN-44** (question tool: "New fix plan after PLAN-43", "Stage a plan after PLAN-44"): PLAN-46 and PLAN-47. The second carries the owner's
  decision of 2026-12-26 that a user may change both after the first login; GDR-DIR-2 changes with it. WS-06 is open again for it.
- **2026-12-27 — PLAN-46 runs beside PLAN-45** (question tool: "Emit with the overlap"): they share `AGENTS.md`, two documents, `git-core/doc/`
  and the test package of `git-core`, no declared production file. PLAN-47 shares `AGENTS.md` alone and is emitted with it.
- **2026-12-27 — three plans for medium findings, all emitted at once** (operator: "analyze landed 47 first, cleanup, condense, land and emit
  then"; then, question tool, all three of three): PLAN-48 anchoring, PLAN-49 workflow and output, PLAN-50 trees and merge base. The behaviour
  choices in them (six) are questions to the owner in each run, with a recommendation.
- **2026-12-27 — the draft expiry is the next plan, and the proxy limit of #278 stays documented** (question tool: "Draft expiry", "Keep it
  documented"): PLAN-51, after PLAN-48. A deadline that passes within the `CONNECT` exchange with an HTTP proxy may end a transfer with a
  `NullPointerException` of the JDK; no catch is added for it. Not chosen now: the index (STORE-C-1 to C-4) and the messages before a binding
  (SEC-C-4).
- **2026-12-28 — the schema limits of `git-forms` are the next plan, emitted beside PLAN-48** (question tool: "Schema limits"): PLAN-52. Not
  chosen now: the messages before a binding with the duties (SEC-C-4, DOCS-2, DOCS-3) and the four-eyes check (SEC-B-4, SEC-B-8).
- **2026-12-28 — messages and duties are the third plan, beside PLAN-51 and PLAN-52** (question tool: "Messages and duties"; the question named
  the overlap on `AGENTS.md` and the usage guides): PLAN-53. SEC-B-5 joined it, since the page of duties answers it. Not chosen now: broken
  commits in a fetch (NEW-STORE-D-1 with m2 of landings/PLAN-48.md).
- **2026-12-28 — the comparison for `LIB-1` is the next plan** (question tool: "LIB-1 comparison"): PLAN-54 in the new WS-09, from the message
  `workflow-implementation-001` of the orchestrator of `cui-workflow` (#288). Not chosen now: the save after a lost answer (STORE-A-1, NEW-STORE-A-1, STORE-A-5),
  which overlaps PLAN-51.
- **2026-12-28 — the major of the merged PLAN-53 goes into PLAN-54** (orchestrator, by the plan profile: a false claim joins the open staged plan): one sentence of
  `doc/duties.adoc`, with three minors of the same pages.
- **2026-12-28 — one checked listing of references is the next plan** (question tool: "Checked listing"): PLAN-55 takes the two majors of PLAN-51 with SEC-B-7 and STORE-C-2, one
  cause. The question named the files of `git-forms` beside PLAN-52. Not chosen: the two majors alone; the majors with the save after a lost answer (STORE-A-1, NEW-STORE-A-1, STORE-A-5).
- **2026-12-29 — two fix plans and the first step of the engine, all emitted at once** (question tool: "All three"): PLAN-56 (majors of PLAN-55 with NEW-STORE-D-1), PLAN-57 (majors of PLAN-52), PLAN-58 (step 1 of ADR-0019). The question named the
  shared documents and that whoever lands later takes `main` in. Not chosen: the engine after both fix plans; the references alone; nothing. The leaf rated the bound of PLAN-52 a blocker, the orchestrator major (landings/PLAN-52.md).
- 2026-12-29 — **handle-open: two items decided by the orchestrator** (threshold 70, the knob). Read at `666e3a56`. Five items carry the marker of 2026-12-25 and are not decided again.
  (1) *The cost of `StoreIndex.open` is worth a fix and goes with the index findings* (85): the cause is one walk over the whole collection per working branch, in the class STORE-C-1, STORE-C-3 and STORE-C-4 name. Follow-up named: one plan
  for `git-store` with the four, after PLAN-56, which changes `StoreIndex.java` and `ListenerDispatch.java`; not staged here.
  (2) *The wait for the transport lock is an accepted limit and is retired* (80): each transfer ahead ends at its deadline since #272, and the usage guide says that the waits add up (`git-store/doc/usage.adoc`, _Limits_, "A slow Git server"). No follow-up.
  (3) *A signature becomes verifiable by commit id* (operator, 2026-12-29: "1"): an addition beside `SignatureVerification.verify`, on which step 4 of ADR-0019 can build. The setting that refuses a finalize over an unverified commit is not
  chosen. Follow-up named: one deliverable of the next `git-store` plan after PLAN-56, which names `SignatureVerification.java`; `doc/duties.adoc` changes with it; not staged here.
  (4) *`VerifyAnchors` gets cheaper, and a later repository of an alias may anchor the subjects of an earlier one whose notes are full* (operator, 2026-12-29: "2"). Follow-ups named, neither staged here: (a) the verification compares each notes commit with the one
  before instead of listing all notes again, in a `git-store` plan after PLAN-56, which has to show that it finds the same proofs, also when the notes tree is rearranged (not tested yet); (b) a plan of its own that starts with an ADR: what a proof in another repository
  refers to, how `VerifyAnchors` reads both, and when a repository counts as full.
  Every item put to the operator is answered; none is left open.
- **2026-12-29 — step 2 of ADR-0019 is the next plan, beside PLAN-56 and PLAN-57** (question tool: "Engine step 2"; the question named the shared files): PLAN-59. Not chosen: the ADR for full anchor notes; nothing until PLAN-56 lands. Six deliverables are not split: the state has one home, so its writer and
  all its readers move together. A draft of the caller goes with a transition as today (orchestrator, from ADR-0019: step 2 changes how a workflow is written and nothing else), which answers the open point of the charter of WS-09.

## Open Defects

Digest of generation 6 (condensed 2026-12-25); the full text is `history.md:3115-3142`.

> ↪ Archived to history.md § "PLAN-36 closed the two majors of PLAN-33 (#243)" — PLAN-36 shipped 2026-12-25 (#243 `e939632e`, landings/PLAN-36.md), five minors in the record
> ↪ Archived to history.md § "PLAN-37 closed the majors of PLAN-24 and PLAN-34 (#256)" — PLAN-37 shipped 2026-12-26 (#256 `2f05c866`, landings/PLAN-37.md); what is left is the entry on its two majors
> ↪ Archived to history.md § "PLAN-43 closed the two majors of PLAN-37 (#268)" — PLAN-43 shipped 2026-12-27 (#268 `aab95b36`, landings/PLAN-43.md)
> ↪ Archived to history.md § "PLAN-34 closed the four-eyes findings, the restore and M3 of PLAN-24 (#249)" — PLAN-34 shipped 2026-12-26 (#249 `aa9d3b97`, landings/PLAN-34.md); its two majors are PLAN-37 deliverables 4 and 5
> ↪ Archived to history.md § "PLAN-35 closed five of the six high findings on one bad input (#262)" — PLAN-35 shipped 2026-12-26 (#262 `458e3c72`, landings/PLAN-35.md); what is left are the next two entries
> ↪ Archived to history.md § "PLAN-44 closed the last high finding of the report (#266)" — PLAN-44 shipped 2026-12-27 (#266 `1910dc2e`, landings/PLAN-44.md)
> ↪ Archived to history.md § "PLAN-46 closed the two majors of PLAN-35 (#276)" — PLAN-46 shipped 2026-12-27 (#276 `12ca8979`, landings/PLAN-46.md)
- **19 medium findings of the report carry no `*Fixed:*` line at `232b777d`, and no high one is open** (counted 2026-12-29 over
  `doc/quality-report/`, the same 19 at `666e3a56`; operator, 2026-12-25: after the high ones). 1 of the 19 has a plan: NEW-STORE-D-1 in PLAN-56. FORMS-B-3 has the line and is not
  closed (landings/PLAN-52.md M1, PLAN-57).
  The largest groups without one are in `git-store` (save 6, index 3).
  [decided 2026-12-25, handle-open (5): stays; the next group is staged on the operator's word when a slot is free; see Decisions]
  [keep: open_item — retire when they are planned]
- **`StoreIndex.open` grows with the square of the documents that have a working branch:** 4.4 s for 1,000, 45 to 51 s for 3,000, measured by
  the run of PLAN-43 (landings/PLAN-43.md); in no finding of the report. The design states the growth and no numbers (`git-store/doc/design.adoc:4063-4066`). No plan.
  Cause: for each working branch the refresh lists every file of the whole collection and then keeps one document (`StoreIndex.java:985`, `files` and `contribute`).
  [decided 2026-12-29, handle-open (1): goes into one plan with STORE-C-1, STORE-C-3 and STORE-C-4, after PLAN-56; see Decisions]
  [keep: open_item — staged on the operator's word]
- **`VerifyAnchors` reads the notes of every notes commit**, so its time grows with the square of the number of proofs, and a repository whose
  anchor notes are full stays full: each checkpoint it still makes has no proof (landings/PLAN-46.md; the usage guide of `git-store` states
  both). Whether a later repository of the alias may anchor the subjects of an earlier one is the owner's. No plan.
  [decided 2026-12-29, handle-open (4), operator: both; the cost in a `git-store` plan after PLAN-56, the later repository with an ADR of its own; see Decisions]
  [keep: open_item — staged on the operator's word]
- **No signature can be verified by commit id** (landings/PLAN-53.md, the open question of SEC-B-5): `SignatureVerification.verify` takes a reference and does not tell
  which commit it walked from, so a verification before a finalize is no proof; `doc/duties.adoc` says so. Either such a call or a setting that refuses a finalize
  over an unverified commit is the owner's. No plan.
  [decided 2026-12-29, handle-open (3), operator: a verification by commit id, in the next `git-store` plan after PLAN-56; no setting; see Decisions]
  [keep: open_item — staged on the operator's word]
> ↪ Archived to history.md § "Open defects settled by cleanup and handle-open (2026-12-29)" — the wait for the transport lock, an accepted and documented limit; what #227 and #229 closed
- **Landing records are incomplete:** the `/land-spec` runs send `total_tokens` unknown by design, and `review-gate` counts 0 review-body
  findings where the runs handled some (#227: 7, #229: 3, #234: 4, #236 and #242: 13, #243: 3, #248: 2, #249: 2, #250: 2; for #255, #256, #259, #260, #262, #268, #272, #275, #276, #278, #279, #280, #285, #286, #289, #291, #293 and #295 the gate counts 6, 2, 2, 2, 8, 3, 2, 3, 3, 2, 8, 8, 3, 2, 4, 1, 2 and 1 but reads none as handled after the merge). For #236, #242, #248, #249, #250, #255, #256, #259, #260, #262, #266, #268, #272, #275, #276, #278, #279, #280, #285, #286, #289, #293 and #295 the Sonar count was
  not re-verified either: the read is `undecidable` after a merge. plan-marshall's to fix; reconcile by re-reading `review-gate` and the PR.
  [decided 2026-12-25, handle-open (6): stays, plan-marshall's to fix; see Decisions]
  [keep: open_item — recurs for every landing until the lane and the gate record them]
> ↪ Archived to history.md § "PLAN-42 closed the two majors of PLAN-40 (#260)" — PLAN-42 shipped 2026-12-26 (#260 `23bd5ef4`, landings/PLAN-42.md)

## Watches

Unchanged since generation 4; its full text is `history.md:2000-2038`.

> ↪ Archived to history.md § "The carry note for Audit Notary is carried (handle-open 2026-12-25)" — closed on the operator's word, handle-open (15)
- **`ConcurrentWritersTest` flakes** in its fixture teardown (lesson `2026-11-22-21-001`); at the next failure keep the log
  verbatim and stage the fix then. (history.md:2009-2010)
  [decided 2026-12-25, handle-open (8): stays, no new failure; see Decisions]
  [keep: open_item — cause unknown, no plan carries it]
- **Rotation: signatures of the moved catalog history.** ADR-0012 and GDR-GEN-8 move the catalog history into `content` by a
  rewrite that loses its signatures; nothing says how it is verified there. (history.md:2014-2016)
  [decided 2026-12-25, handle-open (9): stays, outside this epic; see Decisions]
  [keep: open_item — undecided; the later rotation plan, outside this epic, decides it]
- **JGit lock-directory race on a shared `refs/drafts/<pseudonym>/` directory:** in principle an `IOException` instead of
  `LOCK_FAILURE`; not reproduced. (history.md:2017-2019)
  [decided 2026-12-25, handle-open (10): stays, unreproduced; see Decisions]
  [keep: open_item — unreproduced; retire on a reproduction or a JGit fix]
> ↪ Archived to history.md § "Watches closed by generation 6 (PLAN-18, PLAN-07, PLAN-29)" — closed watches, digested since generation 4

<!-- condensed: history.md -->
