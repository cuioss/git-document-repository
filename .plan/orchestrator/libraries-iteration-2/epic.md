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
> ↪ Archived to history.md § "Queue annotations settled up to the landings of PLAN-56 and PLAN-57 (2026-12-30)" — the landing of PLAN-58, the runs of PLAN-56 and PLAN-57
> ↪ Archived to history.md § "Queue annotations settled up to the landings of PLAN-59 and PLAN-61 (2026-12-30)" — the landings of PLAN-56 and PLAN-57, the runs of PLAN-59, PLAN-60 and PLAN-61
> ↪ Archived to history.md § "Queue annotations settled up to the landings of PLAN-60, PLAN-62 and PLAN-63 (2026-12-31)" — the landings of PLAN-59 and PLAN-61, the runs of PLAN-60, PLAN-62 and PLAN-63
> ↪ Archived to history.md § "Queue annotations settled up to the landings of PLAN-64, PLAN-65 and PLAN-66 (2027-01-02)" — the landings of PLAN-60, PLAN-62 and PLAN-63, the runs of PLAN-64, PLAN-65 and PLAN-66
- **PLAN-65 (#314 `38f7ffe5`), PLAN-66 (#315 `ec24b0a2`) and PLAN-64 (#317 `e619ba7c`) shipped 2027-01-02**, no blocker. PLAN-65 and PLAN-64 left one major each, see Open Defects. Step 4 of ADR-0019 is done.
- **The quality report and its findings belong to the epic `quality-report` from now on** (moved there on the ledger branch); it marks there what is fixed. Both epics share the 3 slots and one land.
- **#296 `666e3a56` moved the module paragraphs of `AGENTS.md` to `doc/module-reference.adoc`** (operator, outside the epic): a spec staged from now on names that file.
- The operator sends the 29 corrections of the client pages to `cui-workflow`; they stand in the same archived message. 3 and 12 are incomplete (landings/PLAN-54.md).
- Waiting minors: m1 and m2 of landings/PLAN-64.md, m1 of landings/PLAN-65.md, m1 and m2 of landings/PLAN-66.md are in PLAN-67.
- **PLAN-67 is staged and emitted 2027-01-02** (WS-08, 4 deliverables): the majors of PLAN-65 and PLAN-64, and m1 of PLAN-64. It leaves `InCoreWriter` to PLAN-01 of `quality-report`.
- Candidates: step 5 of ADR-0019, free since PLAN-64; the ADR for a later repository that anchors the subjects of an earlier one.
- The Audit-Notary side of WS-06 is `handover-audit-notary.md`, carried by the operator; nothing is written there from this epic.
- Closed: the emit of PLAN-30 and PLAN-31, the landings of PLAN-10 and PLAN-29 (history.md:2637-2653).

## Decisions

> ↪ Archived to history.md § "Decisions" — 32 entries of 2026-12-08 to 2026-12-25 that tell what landed, was emitted or was sent (verbatim in generation 6, history.md:2654-3114)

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

- 2026-12-09 — **Audit Notary's five requirements are taken** (`audit-notary-ui-extensibility-001`, epic `ui-extensibility`; operator: fold all five, `anyMembership` names the team only with an option `includeSubTeams`). Every cited fact was checked against `main` and holds. Not a defect, so the profile's severity rule did not apply. Folded: PLAN-18 records D14 and writes R1 to R5 into the concept and requirements; PLAN-19 deliverable 6 takes R2 to R5 (6 of 6); PLAN-20 deliverable 5 takes R1 (5 of 6). Expected Surface unchanged in all three: every path was already declared. PLAN-20 asks the owner for the keyword name (Audit Notary uses `x-catalog`). The reply to Audit Notary is not sent yet. The same day, at the operator's word, PLAN-01's minor L3-1 became deliverable 5 of PLAN-06.

- 2026-12-09 — **Audit Notary's R6 and R7 are staged** (`audit-notary-ui-extensibility-002`, revision 2, amended 2026-12-09; operator: stage the plans). Checked against `main`: the link forms, the registry alias, the allowed-signers file and its lack of a path option all exist as described; the line numbers it cites are older (read at `0f7c7f8`, before PLAN-01's documents) and its statements about its own repository are leads. Not foldable: R6 changes the verification of `git-store`, R7 the registry, the link grammar and the rollover across three modules. Staged in WS-06: **PLAN-23** signers scoped by path (4 deliverables; depends on PLAN-03, PLAN-22) and **PLAN-24** logical aliases, path links and rollover (5; depends on PLAN-20, PLAN-23); both put their open design questions to the owner in their first deliverable (the store's reaction to an offending commit; whether the old link form is dropped, the grammar of a nested link, the resolution across a rollover). The rotation note is folded into PLAN-18's third ADR as D15 (expected surface unchanged: adds no file surface).

- 2026-12-13 — **`verify -Ppre-commit` stays the gate** (owner: "That is the whole idea. keep it. If it is omitted
  somewhere document in order not to omit it"). The two profile keys are set in `.plan/marshal.json`; the resolver does
  not use them yet (plan-marshall defect, see Open Defects). Documented where the gate is omitted: the rule "run
  `verify -Ppre-commit` explicitly as the last task, commit what it rewrites, record the run" in the specs of PLAN-07,
  09, 10, 11, 14, 15, 16, 17, 19, 20, 21, 23, 24 and 25 (not PLAN-04 and PLAN-06: already running), and in `CLAUDE.md`
  of the repository (a separate PR).
- 2026-12-14 — **Descriptors as contracts** (the operator's ingestion finding, `data-contracts-ingestion-2026-12-14-001`,
  read at `ea18209`; spot-checked: the unknown-key divergences hold, its line numbers have moved). Routed as inbound notes
  to the plans that build the area, no deliverable added (PLAN-15 and PLAN-16 are full): D2, D3, D4 to PLAN-14, D1, D5 and
  the `kinds.yaml` `x-` question (D10, for Audit Notary's PLAN-03) to PLAN-15, D8 to PLAN-16, D9 to PLAN-07. D6 (advisory
  schema compatibility report) and D7 (personal-data keyword, a data-protection decision of the owner) fit no staged plan:
  Watch. D10 owes an answer to `ui-extensibility`'s inbox in `cuioss/Audit-Notary` (operator).
- 2026-12-16 — **`throws Exception` on a test method is allowed** (operator, handle-open item 2; closes the Open Defect on the
  `SimplifyTestThrows` recipe). The flag was thin: one CodeRabbit comment in five PRs (`CatalogCheckTest:238` on #156),
  none on #161 or #163, Sonar silent; the test sources hold 1,231 such clauses in 102 files, no broad `catch`, no broad
  `throw new`. The recipe and the build stay. At the operator's word the orchestrator made the one change itself, outside
  the plans: `AGENTS.md`, "No broad catch or throw", three lines (PR #164, `93e48158`, label `skip-bot-review`, landed
  through the merge queue; `build / conclusion` green, the bot checks skipped).

- 2026-12-17 — **PLAN-21's three owner matters are decided** (operator, handle-open): the rewrite of GDR-STORE-21 is confirmed; the two stale `UNREACHABLE` sentences (`doc/requirements/git-store.adoc:47`, `git-store/doc/design.adoc:449`) are reworded by PR #167 (`b44142cf`, merged on the operator's word); ADR 0015's two open questions (the index and the `git-forms` restore read every file whole at 16 MiB, JGit 7.8.1 rebuilds delta-stored binaries in memory) are accepted as documented limits until a plan needs them.
- 2026-12-20 — **A plan run lands its own pull request without asking** (owner: "It must not ask prior merging. it
  should run autonomously untli landed. it should only pause for real issue"). Written into `AGENTS.md`, Git Workflow
  steps 5 and 6, by PR #171 (`9b319b08`), with the review gate required on the enqueued head (CodeRabbit). A change of
  `release.current-version` stays excluded. The same PR added the Sonar provider block to `.plan/marshal.json`, without
  which the runbook lane merged without reading open findings. CodeRabbit was rate-limited on the last push (`b62bf827`,
  its own three points); `review-gate` allowed the merge. `review-gate` counted 0 body findings although the review body
  held an "Architecture Findings" entry: a plan-marshall gap, not yet filed.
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
- 2026-12-24 — **Two rules of PLAN-29's run stand unless the owner objects** (orchestrator, from the decision of 2026-12-24 that
  nobody signs off unrecorded): a call of a transition a `distinct-from` names that is repeated after a lost answer is
  refused as `NOTHING_RECORDED`, and a `distinct-from` that names an `intermediate-save` transition is `MALFORMED` at load.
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
- 2026-12-30 — **handle-open: three items decided by the orchestrator** (threshold 70, the knob). Read at `de07bbb9`. The eight items with a marker of 2026-12-25 or 2026-12-29 are not decided again; those that waited for PLAN-56 are free now.
  (1) *An empty answer after an open that could not check `main`* (90 that it is mended; the way follows the operator's answer). Follow-up named: one deliverable of the next `git-store` plan, with STORE-C-1, STORE-C-3 and STORE-C-4; not staged here.
  (2) *Calls above `git-store` that end at the fault of another branch* (88): a fetch for named branches becomes callable from the modules above, and each of the eight places uses it. Follow-up named: one deliverable of the same plan. `TransitionRunner` and
  `TransitionSave` are files of the running PLAN-59.
  (3) *The allowance of 2,097,152 evaluations across the validations of `required` stays* (85): the run measured a refusal after 2.3 s with it and after 47.8 s with eight times as much, and only a schema that asks at every level of deep data what is left unevaluated
  comes near it. Documented in the usage guide. No follow-up.
- **2026-12-30 — an open may take a branch it could not check out of the clone, and every reader tells** (operator, handle-open: "1"). The fetched reference stays, and the next fetch that can check the branch brings it back. While a branch has a fault, the index that reads it counts as stale, and the
  directory, the catalogs and the inbox answer `UNAVAILABLE` instead of empty; the application still starts. Not chosen: an open that fails when `main` cannot be checked; an open that deletes nothing. Follow-up named: M1 of landings/PLAN-56.md in the next `git-store` plan.
- **2026-12-30 — the visible faults and the lost answer are the next plans, beside PLAN-59** (question tool: "Visible faults + lost answer"; the question named the shared files): PLAN-60 and PLAN-61. Not chosen: one of the two alone; the ADR for full anchor notes beside PLAN-60. The verification by commit id goes into PLAN-61 and not into the
  index plan (orchestrator): PLAN-60 has six deliverables, and the call binds a verification to a pinned finalize, which PLAN-61 works on. The cost of `VerifyAnchors` waits for a later `git-store` plan.
- 2026-12-30 — **handle-open: two items decided by the orchestrator, none put to the operator** (threshold 70, the knob). Read at `4cbf983f`. The items with a marker are not decided again.
  (1) *The checks for CI refuse a unit with a clause of the application* (90): mended, not left as a documented limit; the run is told the clauses, and an unknown one stays an error. Follow-up named: a plan with SEC-B-4 and SEC-B-8.
  (2) *A status that is a symbolic link or larger than 16 MiB* (85): the refusal of the step stays the rule, and the readers follow with a change in `git-store`; nothing the library writes makes such a file. Record only, see Waiting minors.
- **2026-12-30 — the checks for CI and step 3 of ADR-0019 are the next plans, beside PLAN-60** (question tool: "CI checks + engine step 3"; the question named the shared files): PLAN-62 and PLAN-63. Not chosen: the cost of `VerifyAnchors` in place of one of them; the checks for CI alone. PLAN-63 asks the owner two things before its code, since the ADR leaves them
  open: how a unit names the act `save` of a state while the id of a transition is unique, and what another act asks that carries changed content (orchestrator).
- 2026-12-31 — **handle-open: three items decided by the orchestrator, none put to the operator** (threshold 70, the knob). Read at `f4d10738`. The items with a marker are not decided again.
  (1) *A kind with the four-eyes rule and no version, beside a kind that has versions, passes `VerifyFourEyes` in silence* (80): the exit code stays that of the run, since a stricter one would fail every job until each new kind has its first version; the run names the kind on standard error. Follow-up: deliverable 5 of PLAN-64.
  (2) *A reader of the directory stopped for a whole cycle of taking `main` out and back answers once from the state before* (80): closed with a count in the store. Follow-up: deliverable 2 of PLAN-66.
  (3) *`subscribe` inside a save step can call a listener under the transport lock* (85): refused as the other nested calls are. Follow-up: deliverable 2 of PLAN-66.
- **2026-12-31 — the review, the save and finalize findings, and the proofs are the next plans, all emitted at once** (question tool: "All three"; the question named the shared documents and test packages): PLAN-64, PLAN-65 and PLAN-66. Not chosen: the review with the findings alone; the two `git-store` plans alone; the review alone. Two questions go to the owner in the runs: what the default unit
  asks of a review (PLAN-64), and whether a finalize may carry a path outside its document (PLAN-65). SEC-B-2 stays open until that answer.
- 2027-01-02 — **handle-open: three items decided by the orchestrator, none put to the operator** (threshold 70, the knob). Read at `7dded25e`. The items with a marker are not decided again.
  (1) *A draft that puts a file at a directory whose files it does not delete* (85): refused, as GDR-STORE-3 asks and the guide tells the caller to delete the files; the two tests that hold the opposite change. Follow-up named: one deliverable of the plan for the two majors.
  (2) *The test for two approvals at the same time* (90): it has to lose a push (`ScriptedOperations.beforePush`), for a verdict and for a reviewed finalize. Follow-up named: one deliverable of the same plan.
  (3) *Changed content with a second finalize of a finalized document, in a unit without the review* (75): refused, since GDR-FORMS-18 lets only the act `save` change it. Follow-up named: the same plan, with the sentences m2 of landings/PLAN-64.md, m1 of landings/PLAN-65.md, m1 and m2 of landings/PLAN-66.md.
- **2027-01-02 — PLAN-67 alone is emitted from this epic** (operator, question tool, "here 76 only. The other epics plans are strarted from the other epic"; read as PLAN-67): the epic `quality-report` starts its own plans. Not chosen: a split of the slots from here.

## Open Defects

Digest of generation 6 (condensed 2026-12-25); the full text is `history.md:3115-3142`.

> ↪ Archived to history.md § "PLAN-36 closed the two majors of PLAN-33 (#243)" — PLAN-36 shipped 2026-12-25 (#243 `e939632e`, landings/PLAN-36.md), five minors in the record
> ↪ Archived to history.md § "PLAN-37 closed the majors of PLAN-24 and PLAN-34 (#256)" — PLAN-37 shipped 2026-12-26 (#256 `2f05c866`, landings/PLAN-37.md); what is left is the entry on its two majors
> ↪ Archived to history.md § "PLAN-43 closed the two majors of PLAN-37 (#268)" — PLAN-43 shipped 2026-12-27 (#268 `aab95b36`, landings/PLAN-43.md)
> ↪ Archived to history.md § "PLAN-34 closed the four-eyes findings, the restore and M3 of PLAN-24 (#249)" — PLAN-34 shipped 2026-12-26 (#249 `aa9d3b97`, landings/PLAN-34.md); its two majors are PLAN-37 deliverables 4 and 5
> ↪ Archived to history.md § "PLAN-35 closed five of the six high findings on one bad input (#262)" — PLAN-35 shipped 2026-12-26 (#262 `458e3c72`, landings/PLAN-35.md); what is left are the next two entries
> ↪ Archived to history.md § "PLAN-44 closed the last high finding of the report (#266)" — PLAN-44 shipped 2026-12-27 (#266 `1910dc2e`, landings/PLAN-44.md)
> ↪ Archived to history.md § "PLAN-46 closed the two majors of PLAN-35 (#276)" — PLAN-46 shipped 2026-12-27 (#276 `12ca8979`, landings/PLAN-46.md)
> ↪ Archived to history.md § "PLAN-60 closed the empty answer after an open that could not check main (#308)" — PLAN-60 shipped 2026-12-30 (#308 `adf5c0f9`, landings/PLAN-60.md)
> ↪ Archived to history.md § "PLAN-60 closed the calls that end at the fault of another branch (#308)" — PLAN-60, the same landing
> ↪ Archived to history.md § "PLAN-62 closed the refusal of the clauses of an application (#310)" — PLAN-62 shipped 2026-12-30 (#310 `851da60b`, landings/PLAN-62.md)
> ↪ Archived to history.md § "The medium findings of the quality report are planned and landed (#314, #315, #317)" — PLAN-64, PLAN-65 and PLAN-66 shipped 2027-01-02; what is left of STORE-A-3 is the next entry
- **A draft that puts a file at the path of a directory, without deleting its files, removes them all, and save and finalize publish that** (landings/PLAN-65.md M1, major): GDR-STORE-3 asks for a conflict, two tests of
  `ReplacedDirectoryTest` hold the opposite, and the design of `git-core` and the line of STORE-A-3 say that the store refuses it.
  [decided 2027-01-02, handle-open (1): refused; staged 2027-01-02 as deliverable 1 of PLAN-67]
  [keep: open_item — retire with the landing of PLAN-67]
- **The test for two approvals at the same time runs them one after the other** (landings/PLAN-64.md M1, major): `ReviewTest.simultaneousApprovals` loses no push, and the design cites it as the proof. By reading the code is right.
  [decided 2027-01-02, handle-open (2): the test loses a push; staged 2027-01-02 as deliverable 2 of PLAN-67]
  [keep: open_item — retire with the landing of PLAN-67]
> ↪ Archived to history.md § "PLAN-60 closed the cost of opening an index (#308)" — PLAN-60, the same landing; what still grows with documents times working branches is a stated limit
> ↪ Archived to history.md § "PLAN-66 closed the cost of VerifyAnchors (#315)" — PLAN-66 shipped 2027-01-02 (#315 `ec24b0a2`, landings/PLAN-66.md); what is left is the next entry
- **A repository whose anchor notes are full stays full:** each checkpoint it still makes has no proof (landings/PLAN-46.md; stated in the usage guide of `git-store`).
  [decided 2026-12-29, handle-open (4), operator: a later repository of the alias may anchor the subjects of an earlier one, with an ADR of its own; see Decisions]
  [keep: open_item — staged on the operator's word]
> ↪ Archived to history.md § "PLAN-61 closed the verification by commit id (#305)" — PLAN-61 shipped 2026-12-30 (#305 `4cbf983f`, landings/PLAN-61.md)
> ↪ Archived to history.md § "Open defects settled by cleanup and handle-open (2026-12-29)" — the wait for the transport lock, an accepted and documented limit; what #227 and #229 closed
- **Landing records are incomplete:** the `/land-spec` runs send `total_tokens` unknown by design, and `review-gate` counts 0 review-body
  findings where the runs handled some (#227: 7, #229: 3, #234: 4, #236 and #242: 13, #243: 3, #248: 2, #249: 2, #250: 2; for #255, #256, #259, #260, #262, #268, #272, #275, #276, #278, #279, #280, #285, #286, #289, #291, #293, #295, #297, #305, #307, #308, #310, #311, #314, #315 and #317 the gate counts 6, 2, 2, 2, 8, 3, 2, 3, 3, 2, 8, 8, 3, 2, 4, 1, 2, 1, 4, 2, 1, 1, 1, 4, 1, 1 and 6 but reads none as handled after the merge). For #236, #242, #248, #249, #250, #255, #256, #259, #260, #262, #266, #268, #272, #275, #276, #278, #279, #280, #285, #286, #289, #293, #295, #297, #298, #302, #305, #307, #308, #310, #311, #314, #315 and #317 the Sonar count was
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
