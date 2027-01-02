<!-- condense-generation: 1 -->
# History: libraries-iteration-2 — the verbatim record of the epic narrative, kept append-only, cited by `history.md:START-END`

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

## Queue annotations

- **All rows** — hold until the first epic's PLAN-35-exception-handling (running since 2026-12-07) has landed and
  been analysed: it touches all six modules and every code plan here starts on its result. Its owner rule (no
  `catch`/`throw` of raw `Throwable`, `Exception`, `RuntimeException`, `Error` outside framework code) binds every
  plan of this epic.
- **PLAN-01** — lane is **Claude Code directly** (the operator, 2026-12-07: "implemented by claude code directly
  without plan-marshall, not runbook as well"). The row's `lane` field says `plan-marshall` only because the lane
  vocabulary has no other value; `next` must NOT emit a `/plan-marshall` command for it. The hand-off is the prompt in
  the spec's `## Hand-Off Command`. It runs first and alone: it rewrites the documents every other plan edits. One PR per
  deliverable, merged in order (owner, 2026-12-08); the other plans wait for all six. Re-emitted on 2026-12-08 with
  the updated prompt.
- **PLAN-02 to PLAN-06** — one container plan per module (the first epic's HO-5). Scope 2: two may run together when
  their modules differ; PLAN-06 waits for PLAN-03 (store accessor, `PersonDirectory` interface), PLAN-04's
  pseudonym check waits for PLAN-03's author lookup.
- **PLAN-07** — after PLAN-06, PLAN-17 and PLAN-21 (same files of `git-directory`; its image goes through PLAN-21's
  binary content service); may run beside PLAN-11 (its image does not use the `files/` slot).
- **PLAN-08** — documents only (concept, ADR, requirements, module structure); after PLAN-18, whose read-access ADR it
  cites (owner, 2026-12-08, second grilling), and after PLAN-22 (same concepts; cleanup 2026-12-08); may run beside a
  container plan.
- **PLAN-09, PLAN-10** — in that order, after PLAN-08 and PLAN-07; PLAN-10 also after PLAN-16 (the workflow model it computes tasks from).
- **PLAN-11** — after PLAN-17 and PLAN-21 (same files of `git-store` and `git-forms`; attachments through PLAN-21).
- **PLAN-21** — after PLAN-17 (same `git-store` files), before PLAN-07 and PLAN-11; never in parallel with another
  `git-store` or `git-core` plan.
- **PLAN-14** — after PLAN-11 (uses its reserved block). PLAN-12 and PLAN-13 are retired.
- **PLAN-15, PLAN-16** — after PLAN-14, in that order (same files of `git-forms`: the chain is PLAN-04, 17, 11, 14, 15, 16). The Audit-Notary side of WS-06 is `handover-audit-notary.md`, for the operator to carry to that repository's
  orchestrator; nothing is written there from this epic.
- **PLAN-17** — after PLAN-04 and PLAN-06 (it changes the same `git-store`, `git-forms` and `git-directory` files as the
  container plans and runs on their result); never in parallel with PLAN-03, PLAN-04 or PLAN-06. Before PLAN-11 and PLAN-07 (owner, 2026-12-08).
- **PLAN-18 to PLAN-20 (WS-07, tags and search)** — PLAN-18 documents only, after PLAN-01, may run beside a
  container plan (shares `doc/adr/` with PLAN-08: each takes the next free number); PLAN-19 after PLAN-18 and PLAN-07
  (same `GitPersonDirectory` and person entry files); PLAN-20 after PLAN-19 and PLAN-16, the end of the `git-forms`
  chain. PLAN-10 now also waits for PLAN-20, and PLAN-15 for PLAN-18 (their reads follow the convention).
- **PLAN-22 (WS-07, domain terms)** — after PLAN-02, PLAN-05 and PLAN-18, and alone (owner, 2026-12-08, third
  grilling, Q1: it renames across `git-store`, `git-forms`, `git-timestamp`, the concepts and the requirements,
  which PLAN-02, PLAN-05, PLAN-08 and PLAN-18 also change; PLAN-08 therefore waits for it); PLAN-03 waits for it,
  so every code plan above `git-core` is written in the new terms (finalize, version).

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

## Open Defects

- None of its own yet. The carried findings are owned by PLAN-01 to PLAN-06 (see each spec's Deliverables).

## Watches

- **`-Ppre-commit` rewrites outside the footprint** (carried, HO-19): every code plan's Done-when reports it; the first
  landing that reports none retires it. — at each landing.
- **The `lane` vocabulary has no value for a Claude-Code-direct plan** (PLAN-01): a plan-marshall tooling gap; route
  to plan-marshall's lessons-routing inbox if it hurts at `next`. — at PLAN-01's emit.
<!-- end-condense-generation: 1 -->

## PLAN-01: the lane vocabulary has no value for a Claude-Code-direct plan (Watch, retired 2026-12-09)

- **The `lane` vocabulary has no value for a Claude-Code-direct plan** (PLAN-01): a plan-marshall tooling gap; route
  to plan-marshall's lessons-routing inbox if it hurts at `next`. — retired 2026-12-09: PLAN-01 shipped, `next` ran
  without trouble over its terminal row, and no other plan of this epic is a direct run.
<!-- condense-generation: 2 -->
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

- **PLAN-01** — lane is **Claude Code directly** (the operator, 2026-12-07: "implemented by claude code directly
  without plan-marshall, not runbook as well"). The row's `lane` field says `plan-marshall` only because the lane
  vocabulary has no other value; `next` must NOT emit a `/plan-marshall` command for it. The hand-off is the prompt in
  the spec's `## Hand-Off Command`. It runs first and alone: it rewrites the documents every other plan edits. One PR per
  deliverable, merged in order (owner, 2026-12-08); the other plans wait for all six. Re-emitted on 2026-12-08 with
  the updated prompt.
- **PLAN-02 to PLAN-06** — one container plan per module (the first epic's HO-5). Scope 2: two may run together when
  their modules differ; PLAN-06 waits for PLAN-03 (store accessor, `PersonDirectory` interface), PLAN-04's
  pseudonym check waits for PLAN-03's author lookup.
- **PLAN-07** — after PLAN-06, PLAN-17 and PLAN-21 (same files of `git-directory`; its image goes through PLAN-21's
  binary content service); may run beside PLAN-11 (its image does not use the `files/` slot).
- **PLAN-08** — documents only (concept, ADR, requirements, module structure); after PLAN-18, whose read-access ADR it
  cites (owner, 2026-12-08, second grilling), and after PLAN-22 (same concepts; cleanup 2026-12-08); may run beside a
  container plan.
- **PLAN-09, PLAN-10** — in that order, after PLAN-08 and PLAN-07; PLAN-10 also after PLAN-16 (the workflow model it computes tasks from).
- **PLAN-11** — after PLAN-17 and PLAN-21 (same files of `git-store` and `git-forms`; attachments through PLAN-21).
- **PLAN-21** — after PLAN-17 (same `git-store` files), before PLAN-07 and PLAN-11; never in parallel with another
  `git-store` or `git-core` plan.
- **PLAN-14** — after PLAN-11 (uses its reserved block). PLAN-12 and PLAN-13 are retired.
- **PLAN-15, PLAN-16** — after PLAN-14, in that order (same files of `git-forms`: the chain is PLAN-04, 17, 11, 14, 15, 16). The Audit-Notary side of WS-06 is `handover-audit-notary.md`, for the operator to carry to that repository's
  orchestrator; nothing is written there from this epic.
- **PLAN-17** — after PLAN-04 and PLAN-06 (it changes the same `git-store`, `git-forms` and `git-directory` files as the
  container plans and runs on their result); never in parallel with PLAN-03, PLAN-04 or PLAN-06. Before PLAN-11 and PLAN-07 (owner, 2026-12-08).
- **PLAN-18 to PLAN-20 (WS-07, tags and search)** — PLAN-18 documents only, after PLAN-01, may run beside a
  container plan (shares `doc/adr/` with PLAN-08: each takes the next free number); PLAN-19 after PLAN-18 and PLAN-07
  (same `GitPersonDirectory` and person entry files); PLAN-20 after PLAN-19 and PLAN-16, the end of the `git-forms`
  chain. PLAN-10 now also waits for PLAN-20, and PLAN-15 for PLAN-18 (their reads follow the convention).
- **PLAN-22 (WS-07, domain terms)** — after PLAN-02, PLAN-05 and PLAN-18, and alone (owner, 2026-12-08, third
  grilling, Q1: it renames across `git-store`, `git-forms`, `git-timestamp`, the concepts and the requirements,
  which PLAN-02, PLAN-05, PLAN-08 and PLAN-18 also change; PLAN-08 therefore waits for it); PLAN-03 waits for it,
  so every code plan above `git-core` is written in the new terms (finalize, version).
- Closed: the hold of every row until the first epic's PLAN-35 landed was lifted on 2026-12-08 (PR #118,
  `d3d2fff`); its no-broad-catch rule still binds every plan (history.md:41-44).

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

## Open Defects

- None open from the first epic: its findings are deliverables of the container plans (history.md:223-226).
- **PLAN-01's landing is incomplete** (`plan-01-docs-readable-001.md`, `landing-check`: `complete: false`, all 17
  required keys missing): it is a prose report with no `landing-facts` block, as expected for a direct Claude Code run.
  Reconciled as far as git and CI bear it out (landings/PLAN-01.md); tokens, review numbers and Sonar are unknown.
  Recurs for any plan not run through plan-marshall; fold further recurrences here.
  [keep: open_item — a recurring defect class: any later plan not run through plan-marshall folds into it]
- **PLAN-05's landing is incomplete** (`plan-05-timestamp-leftovers-007.md`, `landing-check`: `complete: false`, missing
  `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled`, all three sent as `unknown`
  because no lifecycle step records them). Reconciled: the re-read by `review-gate` gives 0, 0, 0 (handled not
  re-verified); nothing was lost, but a plan-marshall lane in this plugin version leaves these keys unknown. Folds
  recurrences of the same three keys. **Recurred with PLAN-02** (`plan-02-core-leftovers-014.md`: the same three keys
  plus `sonar_open_new_issues`, all `unknown`); re-read by `review-gate` for #137: 0, 0, 0, `merge_allowed: true`.
  **Recurred with PLAN-18** (`plan-18-tags-concept-011.md`: the same four plus `effort`); re-read by `review-gate`
  for #140 after the merge: 0 open threads, 1 review-body finding, 0 disposed, `merge_allowed: false` (the finding is
  minor and listed in the PR body).
  **Recurred with PLAN-22** (`plan-22-domain-terms-012.md`: the three keys plus `effort`); re-read by `review-gate`
  for #143 to #146: 0 open threads, one finding on #146 not disposed.
  **Recurred with PLAN-06** (`directory-leftovers-018.md`: `effort`, the three review keys and `sonar_open_new_issues`);
  re-read by `review-gate` for #156: 0, 0, 0, `merge_allowed: true`.
  [keep: open_item — recurs for every plan-marshall landing until the lane records them]

- **The `quality-gate` command does not run the profile `CLAUDE.md` names** (PLAN-22 candidate 008, checked
  2026-12-11): `architecture resolve --command quality-gate` gives `verify`, `CLAUDE.md` names `verify -Ppre-commit`. A
  plan can pass its gate without license headers and OpenRewrite having run. The operator decides which is right.
  **Recurred with PLAN-03** (candidate 042: its tasks and its gate ran plain `verify`, and `verify -Ppre-commit`
  rewrote files late). Two plans in a row.
  **Decided 2026-12-13 (owner): `verify -Ppre-commit` stays the gate; where a command omits it, the omission is
  documented so that nobody omits it.** Root cause found: the keys `build.maven.profiles.map.canonical=pre-commit:quality-gate`
  and `build.maven.profiles.mutating=pre-commit` are set in `.plan/marshal.json` and the enrichment does map `pre-commit`
  (checked: `enrich_maven_module` returns it as `quality-gate`, `mutating: true`, and the merged command is
  `verify -Ppre-commit -pl git-store -am`), but the resolver never asks for the enrichment: `_needs_profile_enrichment`
  (manage-architecture `_cmd_client_query.py:877-895`) compares the whole executable strings, which differ by the
  `--canonical quality-gate` and `--canonical verify` suffixes, so it returns False. `architecture resolve --command
  quality-gate` therefore still gives plain `verify` (checked after `discover --force`, 2026-12-13). Until plan-marshall
  is fixed: every staged spec except PLAN-04 and PLAN-06 (already running) carries the rule "run `verify -Ppre-commit`
  explicitly as the last task, commit what it rewrites, record the run"; at the analysis of PLAN-04 and PLAN-06 check
  that a `-Ppre-commit` run is recorded and what it rewrote. Candidate lesson for plan-marshall written (filed as
  `libraries-iteration-2-012`, PR #2131). **Checked 2026-12-14:** PLAN-04 ran the profile (four rewrite commits);
  PLAN-06 ran it too (candidate 007 shows its rewrites; the rewrite commits were not read).
  [keep: open_item — plan-marshall defect; retire when the resolver returns the profile, then drop the spec lines]

- **The gate's `SimplifyTestThrows` recipe contradicts the no-broad-catch rule** (PLAN-06 candidate 007, 2026-12-14):
  `verify -Ppre-commit` (OpenRewrite `SimplifyTestThrows` from `cui-java-parent`) rewrites a specific `throws
  IOException` of a test method back to `throws Exception` (1,071 such declarations in the test sources); CodeRabbit cites
  the owner's rule of 2026-12-07 on each new one (`CatalogCheckTest:238`, `SaveStepTest` lines 613, 676, 713, 981,
  1309), and a fix cannot close the finding because the next gate run undoes it. PLAN-06's operator kept the rewrite.
  The owner decides one of: exclude the recipe in this repository's pre-commit profile, record test methods as an
  exemption in `AGENTS.md` and tell CodeRabbit, or accept the recurring comment.
  [keep: open_item — owner decision outstanding]

## Watches

> ↪ Archived to history.md § "PLAN-01: the lane vocabulary has no value for a Claude-Code-direct plan (Watch, retired 2026-12-09)" — PLAN-01 shipped, the watch was retired, and no other plan of this epic is a direct run
- **ADR-0014 D17 to D24 are not the owner's** (PLAN-08): unknown recipients, notification window, retention start, send
  during erasure, link template without an absolute link, one channel per type, empty recipient branch, a failed save
  staying failed. Requirements on `main` cite them. Retire when the owner has confirmed or changed them.
  [keep: open_item — owner confirmation outstanding]
- **Six change requests for `git-core` from the client plan PLAN-PV-10** (`plan-marshall/pm-mcp-core`, sender
  `rb-pv-10-git-core-snapshot-migration`, messages 001 to 006, filed 2026-12-13 on the ledger branch and drained
  2026-12-13). Each names a gap and what it unblocks; the `git-core` side of every claim was read at `fa93308` and
  holds (evidence in the client repository is a lead): (1) a merge-base read (`CONFLICT` for unrelated histories,
  criss-cross tie-break stated); (2) a blame read on `RepositoryReader` with `BINARY_FILE` and `RANGE_REFUSED`;
  (3) `WorktreeStatus` with `conflicting` as its own set and `ignored` on request; (4) a commit of an explicit path
  set with its refusals; (5) `snapshot` with `SYMLINK` and `GITLINK` kinds and a path prefix; (6) `readFile` on any git
  directory, bare or not, and the outcomes `NO_COMMON_ANCESTOR`, `BINARY_FILE`, `RANGE_REFUSED`, `PATH_NOT_FOUND`,
  `UNAVAILABLE`. `doc/clients/pm-mcp-core.adoc` names such gaps as requests to this repository. They are features, not
  defects, so the `consolidating` profile does not make them deliverables of an existing plan; the operator staged
  them as **PLAN-25-git-core-client-gaps** on 2026-12-13 ("all as proposed"): WS-02, one container plan of `git-core`,
  six deliverables, no open dependency, overlapping PLAN-21 on `git-core`.
  [keep: open_item — retire when PLAN-25 ships]
- **PLAN-03's requirement lines need the owner's word** (landings/PLAN-03.md M2): GDR-STORE-5 and 6 (version ceiling),
  GDR-STORE-7 (expiry answers a conflict at once), GDR-STORE-13 and 20 (`Source-Commit`, reserved keys). The ceiling and
  the expiry are decided; the trailer is traceable only to PLAN-29 L3-3.
  [keep: open_item — owner confirmation outstanding]
- **Audit-Notary still names `anchor.releases`** (`doc/specification/configuration.adoc:163`): the key is now
  `anchor.versions` and the old one is ignored silently, so an `anchor.releases: false` anchors every version.
  [keep: open_item — the consumer has not been told]
- **`ConcurrentWritersTest` still flakes** (fixture teardown, PLAN-22 candidate 005; lesson `2026-11-22-21-001`).
  [keep: open_item — cause unknown, no plan carries it]
- **Work from PLAN-18 without a deliverable** (operator): GDR-STORE-25 (draft search), GDR-DIR-15 (tags on catalog
  entries) and the own tag write for bound entries (GDR-DIR-12). PLAN-19 holds six of six; the choice is a new plan or
  a PLAN-19 over the cap. Decide before PLAN-19 is emitted.
  [keep: open_item — requirements with no plan]
- **Rotation: signatures of the moved catalog history** (landings/PLAN-18.md M2): ADR-0012 and GDR-GEN-8 move the
  catalog history into `content` by a rewrite that loses its signatures, and say nothing about verification there or
  about author names. Retire when the later rotation plan, outside this epic, has decided it.
  [keep: open_item — undecided, no plan in this epic]
- **Owner question from PLAN-02's landing** (landings/PLAN-02.md L1-3): `doc/requirements/general.adoc:81` and
  `git-store.adoc:39` say a save or release whose push the remote refuses permanently ends at once; the owner accepted on
  2026-12-09 that a permanent `failed to update ref` is `LEASE_REFUSED` and retried. Does the requirement text name the
  limit, or stay? The usage guide and `git-store/doc/design.adoc` name one limit of three (a minor, kept in the record).
  [keep: open_item — owner question unanswered]
- **Owner questions from PLAN-01's landing** (landings/PLAN-01.md § Follow-Ups, five items): ULID sentence for PLAN-11,
  `create`'s `NOT_BINDABLE` on a pseudonym collision, one refusal precedence for GDR-DIR-2, routing of the minors L3-2 to L3-4, the JGit 7.8.1 lock-directory race. L3-1 is routed to PLAN-06 (2026-12-09); the rest
  is unstaged and asked at the next operator turn.
  [keep: open_item — owner questions remain unanswered]

<!-- condensed: history.md -->

- **GDR-FORMS-13 and the person check go beyond the owner's Q3** (PLAN-04 landing M2, 2026-12-14): the format name
  `gdr-person`, "at the field's pointer", "every save and every finalizing transition", and the list rule (a value
  held as often as the tip holds it, which `design.adoc:1671` calls "owner's decision of 2026-12-13", not in the
  ledger). Confirmation owed; the question is in PLAN-15.
  [keep: open_item — retire on the owner's word]
- **PLAN-06 went beyond the owner's word in three places** (landings/PLAN-06.md M1, M2, m3, 2026-12-14): the public
  `SaveStep.Attempt` views `tipBlobIds`, `blobIds`, `tipModes`, `modes` (every other implementor breaks; the operator
  did not answer when told); the new GDR-STORE-3 line "a save whose commit would hold the tip's tree writes no commit
  and reports saved with that tip" (the attestation of such a save is recorded nowhere; the PR body says the owner
  approved it, the ledger holds no such decision); and `LocalRepositoryExtension.keepGarbageCollectionInForeground`
  with a test on a JGit-internal class. Confirmation owed.
  [keep: open_item — retire on the owner's word]
- **PLAN-03's owner question on `pseudonym()` is still unanswered at `1518243b`** (PLAN-06's inbound note, checked in
  its landing l1): the pseudonym a first `login()` holds in memory is answered to every thread, so a write by another
  thread is authored under a pseudonym with no entry, orphaned if the person later binds to another one. Keep, or
  refuse writes until an entry exists? No staged plan decides it.
  [keep: open_item — owner question unanswered]
<!-- end-condense-generation: 2 -->

## PLAN-01: owner questions from PLAN-01's landing (Watch, closed 2026-12-21 by PLAN-07)

- **Owner questions from PLAN-01's landing** (landings/PLAN-01.md § Follow-Ups, five items): ULID sentence for PLAN-11,
  `create`'s `NOT_BINDABLE` on a pseudonym collision, one refusal precedence for GDR-DIR-2, routing of the minors L3-2 to L3-4, the JGit 7.8.1 lock-directory race. L3-1 is routed to PLAN-06 (2026-12-09); the rest
  is unstaged and asked at the next operator turn.
  **Decided 2026-12-16 (handle-open item 10, on the operator's word "decide everywhere you have a recommendation"):**
  (1) ULID sentence: a note in PLAN-11's spec, no deliverable (PLAN-11 is 6 of 6). (2) `create` keeps the held
  pseudonym and `NOT_BINDABLE`: kept, consistent with the item-5 decision; noted in PLAN-07. (4) minors L3-2 to L3-4
  stay in the landing record; L3-1 is a note in PLAN-07 beside deliverable 6 (same file). (5) the JGit lock-directory
  race stays a watch, not investigated (below). **Still open: (3)** one refusal precedence for `pseudonym`, `login`, `bind`
  and `create` (a behaviour change; no recommendation without reading the four paths).
  **Decided 2026-12-16 (operator, second handle-open, item 1, proposal 1):** one order for the four: an unavailable
  directory, then malformed input, then state. Read at `491e90ec`: `login` and `bind` already do it; `create` checks the
  entered name and memberships and the pair before the directory is read (`GitPersonDirectory.java:1017-1040`). Follow-up
  named: folded into **deliverable 6 of PLAN-07** (title and Done-when extended, no new deliverable; lint 0).
  **Closed 2026-12-21:** PLAN-07 shipped (#174, `0e1620d9`); the order (directory unavailable, malformed input, state)
  is delivered, landings/PLAN-07.md. Nothing is open here.

## PLAN-03: pseudonym() of a pair without an entry (Watch, closed 2026-12-21 by PLAN-07)

- **PLAN-03's owner question on `pseudonym()` is still unanswered at `491e90ec`** (re-read 2026-12-16: `GitPersonDirectory.java:758-766`, `heldInMemory.get` answers every thread; first noted at `1518243b`) (PLAN-06's inbound note, checked in
  its landing l1): the pseudonym a first `login()` holds in memory is answered to every thread, so a write by another
  thread is authored under a pseudonym with no entry, orphaned if the person later binds to another one. Keep, or
  refuse writes until an entry exists? No staged plan decides it.
  **Decided 2026-12-16 (operator, handle-open item 5, proposal 1): refuse.** `pseudonym()` of a pair without an entry is
  refused on every thread; the bind's own save keeps its thread-bound hold. Re-read: `create` saves under the held
  pseudonym, only `bind` of a prefilled entry takes another one. Follow-up named: **deliverable 6 of PLAN-07** (appended
  in the same act, PLAN-07 now 6 of 6; surface +5 entries, no overlap), with the GDR-DIR-3 line on the owner's word given
  here. The application flow of Audit Notary (writes between `login` and `create`/`bind`) was not read.
  **Closed 2026-12-21:** delivered by PLAN-07 (#174): `pseudonym` refuses a pair without an entry on every thread, except
  to the save of that pair's own `create` or `bind`. The effect on callers that wrote before `create`/`bind` is the
  open point of the Watch "PLAN-07 went beyond its spec" below.

## PLAN-08: ADR-0014 D17 to D24 are not the owner's (Watch, closed 2026-12-21)

- **ADR-0014 D17 to D24 are not the owner's** (PLAN-08): unknown recipients, notification window, retention start, send
  during erasure, link template without an absolute link, one channel per type, empty recipient branch, a failed save
  staying failed. Requirements on `main` cite them. **Confirmed as written 2026-12-16 (operator, handle-open item 6,
  proposal 1; D18's possible double notification included).** Follow-up named: the ADR's sentence "They are not the
  owner's, and the owner may change them" (`doc/adr/0014-…adoc:131`) takes the confirmation date (an ADR edit; not made,
  awaiting the operator).
  **Closed 2026-12-21:** the sentence now reads "These rules close gaps the decisions above leave. The owner confirmed them
  on 2026-12-16, and the owner may change them." (#178, `ad4f7b78`). Nothing is open here.

## PLAN-03: the requirement lines that needed the owner's word (Watch, closed 2026-12-21)

- **PLAN-03's requirement lines need the owner's word** (landings/PLAN-03.md M2): GDR-STORE-5 and 6 (version ceiling),
  GDR-STORE-7 (expiry answers a conflict at once), GDR-STORE-13 and 20 (`Source-Commit`, reserved keys). The ceiling and
  the expiry are decided; the trailer is traceable only to PLAN-29 L3-3.
  **Confirmed 2026-12-16 (operator, handle-open item 7, proposal 1):** `Source-Commit` last on every version commit and the
  three reserved keys stand (re-read at `491e90ec`: GDR-STORE-13 and -20; the code reads it back at
  `TransitionContext.java:54`, `:353`). The ceiling and the expiry were decided before; "GDR-STORE-5" in this entry was
  stale (the ceiling is GDR-STORE-6). Follow-up named: the source line of GDR-STORE-13 takes the confirmation date (a
  requirement line; not edited, awaiting the operator).
  **Closed 2026-12-21:** GDR-STORE-13 carries the `Source:` line of the confirmation (#179, `0a892a79`). Nothing is open here.

## PLAN-04: GDR-FORMS-13 and the person check go beyond the owner's Q3 (Watch, closed 2026-12-21)

- **GDR-FORMS-13 and the person check go beyond the owner's Q3** (PLAN-04 landing M2, 2026-12-14): the format name
  `gdr-person`, "at the field's pointer", "every save and every finalizing transition", and the list rule (a value
  held as often as the tip holds it, which `design.adoc:1671` calls "owner's decision of 2026-12-13", not in the
  ledger). Confirmation owed; the question is in PLAN-15.
  **Confirmed 2026-12-16 (operator, handle-open item 11, proposal 1):** the format name `gdr-person`, the check at the
  field's pointer on every save and finalizing transition, and the list rule stand as written. Follow-up named: the
  source line at `git-forms/doc/design.adoc:1671` ("owner's decision of 2026-12-13") takes the 2026-12-16 confirmation
  (a design-text edit; not made, awaiting the operator); PLAN-15's question is answered and needs no deliverable.
  **Closed 2026-12-21:** the source phrase reads "(owner's decision of 2026-12-13, confirmed on 2026-12-16)" (#180,
  `90041dd0`). Nothing is open here.

## PLAN-06: PLAN-06 went beyond the owner's word in three places (Watch, closed 2026-12-21)

- **PLAN-06 went beyond the owner's word in three places** (landings/PLAN-06.md M1, M2, m3, 2026-12-14): the public
  `SaveStep.Attempt` views `tipBlobIds`, `blobIds`, `tipModes`, `modes` (every other implementor breaks; the operator
  did not answer when told); the new GDR-STORE-3 line "a save whose commit would hold the tip's tree writes no commit
  and reports saved with that tip" (the attestation of such a save is recorded nowhere; the PR body says the owner
  approved it, the ledger holds no such decision); and `LocalRepositoryExtension.keepGarbageCollectionInForeground`
  with a test on a JGit-internal class. Confirmation owed. **Confirmed 2026-12-16 (operator, handle-open item 4, proposal 1):
  all three stand as the owner's decisions** (re-read at `491e90ec`: `SaveStep.java:144`, `git-store.adoc:38`,
  `LocalRepositoryExtension.java:156`). Follow-up named: the GDR-STORE-3 line takes the date of the confirmation in its
  source note (a requirement line; not edited, awaiting the operator). Note for the record: `SaveReceipt.commitId()` of
  such a save is the existing tip (landings/PLAN-17.md L3-13).
  **Closed 2026-12-21:** GDR-STORE-3 carries the `Source:` line of the confirmation (#177, `fc7b5881`). Nothing is open here.

## plan-marshall's ledger worktree carried uncommitted messages of this epic (Open Defect, closed 2026-12-21)

- **plan-marshall's ledger worktree carries uncommitted messages of this epic** (2026-12-21): 117 `libraries-iteration-2`
  messages (`-013` to `-129`) and three `client-framework-aspects-088` to `-090` of another session, written into
  `~/git/plan-marshall/.plan/local/worktrees/_orchestrator`, which now sits on `origin/main` `4f3923829` (its old branch
  held only squash-merged content, verified equal to `e18e79957`). Its own `land` carries them.
    **Closed 2026-12-21 (operator: "send the pm messages and land them"):** plan-marshall's own land had already carried them: #2171
  (`f073d32ab`, 120 paths, 14:55 UTC) is on `origin/main` of `cuioss/plan-marshall` and holds 129 `libraries-iteration-2` messages
  (`-120` to `-129` included) in `lessons-routing/inbox/`; its worktree is clean and equals `origin/main`. The three
  `client-framework-aspects` messages went with it. Nothing was sent or landed by this session.

<!-- condense-generation: 3 -->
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

- **PLAN-14 / PLAN-19 shipped (2026-12-23):** PLAN-14 #206 `22b0a23c` (landings/PLAN-14.md), PLAN-19 #208 `a6b18dfc`
  (landings/PLAN-19.md), both reconciled and archived. Their deliverable-grade findings went to PLAN-15 (deliverable 7),
  PLAN-26 (deliverable 4) and PLAN-28 (deliverable 4). Admissible now: PLAN-15, PLAN-26, PLAN-28; PLAN-15 and PLAN-28 both
  claim `git-store` main sources and documents, PLAN-26 shares only `AGENTS.md` with either.
- **PLAN-11 / PLAN-28 / PLAN-14 / PLAN-19 (2026-12-22):** PLAN-11 shipped (#204 `e85c9a77`, landings/PLAN-11.md). Its
  git-store follow-ups are PLAN-28, which runs after PLAN-19 (both rewrite `git-store` main, test and documents). PLAN-14
  and PLAN-19 were emitted together (operator): they share only `AGENTS.md`.
- **Shipped plans (digest):** PLAN-01 (lane: Claude Code directly, first and alone, one PR per deliverable) — history.md:282-287; PLAN-02 to PLAN-06 (one container plan per module, scope 2) — history.md:288-290; PLAN-08 (documents only, after PLAN-18 and PLAN-22) — history.md:293-295; PLAN-22 (domain terms, alone) — history.md:309-312; the hold of every row until the first epic's PLAN-35 (lifted 2026-12-08) — history.md:313-314. Their sequencing is settled; the live notes follow.
- **PLAN-27** — model trial (operator, 2026-12-20): run on Fable 5.2 in one session with the short runbook
  `.plan/temp/implement-spec.md` (local, not tracked), not with the runbook lane text or `/plan-marshall`. The row's lane
  is `runbook`, the closest value. PLAN-07 is merged (#174, `0e1620d9`) and `main` is at it; PR #171 (the Sonar provider
  config) is merged. The run merges its own pull request and pauses only for a real problem. Its landing's Residue says
  what the short runbook missed. **Usage baseline (operator, 2026-12-21):** the run is exclusive, so its cost is read as
  a before/after difference of the account usage, not from a `/cost` request: Fable usage **0** and weekly usage
  **29%** before the run. The landing's `total_tokens` stays `unknown`; the operator reads the figures after the run.
  **Started 2026-12-21 (operator: "is running"; worktree `27-jgit-8-java-25`, branch `feature/27-jgit-8-java-25`, no commit yet
  at 17:19 UTC):** the row is `running` on the operator's word. Weekly usage read **30%** shortly after the start (baseline 29%).
  The run is exclusive; nothing else is emitted while it runs.
  **Shipped 2026-12-22** (#184 `205f1162`, #186 `5d8910dc`, landings/PLAN-27.md): no blocker, no major, two minors in `git-store`.
  **Usage read by the operator:** Fable 14 %, weekly 36 % (baseline 0 and 29 %); the token counting changed in the night and
  counts half afterwards, so the figures are imprecise for this run.
- **PLAN-07** — **Shipped 2026-12-21** (#174, `0e1620d9`, landings/PLAN-07.md). Was: after PLAN-06, PLAN-17 and PLAN-21
  (same files of `git-directory`; its image goes through PLAN-21's binary content service). PLAN-19, PLAN-26, PLAN-09
  and PLAN-10 change the same person and directory files: they are read again at `main` before each emit.
- **PLAN-09, PLAN-10** — in that order, after PLAN-08 and PLAN-07; PLAN-10 also after PLAN-16 (the workflow model it computes tasks from).
- **PLAN-09 and PLAN-25** — first plans through the project skill `/land-spec` (Fable 5.2, effort high), run concurrently
  2026-12-22 (they share `AGENTS.md` only). **Shipped 2026-12-22:** PLAN-09 #197 `fcc5d737` (landings/PLAN-09.md: no
  blocker or major); PLAN-25 #199 `da05a2b5` (landings/PLAN-25.md: one major, L3-1, a listed ignored path is left out
  of the commit silently). Both runs merged `main` in while open and passed the gates again; neither collided.
- **PLAN-11** — after PLAN-17 and PLAN-21 (same files of `git-store` and `git-forms`; attachments through PLAN-21).
- **PLAN-26** — after PLAN-19 (same `Catalogs`, `GitPersonDirectory` and `DirectoryConfiguration` files); before or beside PLAN-20; never in parallel with PLAN-07 or PLAN-19.
- **PLAN-21** — after PLAN-17 (same `git-store` files), before PLAN-07 and PLAN-11; never in parallel with another
  `git-store` or `git-core` plan. **Shipped 2026-12-17** (landings/PLAN-21.md): PLAN-07 and PLAN-11 are unblocked.
- **PLAN-14** — after PLAN-11 (uses its reserved block). PLAN-12 and PLAN-13 are retired.
- **PLAN-15, PLAN-16** — after PLAN-14, in that order (same files of `git-forms`: the chain is PLAN-04, 17, 11, 14, 15, 16). The Audit-Notary side of WS-06 is `handover-audit-notary.md`, for the operator to carry to that repository's
  orchestrator; nothing is written there from this epic.
- **PLAN-17** — after PLAN-04 and PLAN-06 (it changes the same `git-store`, `git-forms` and `git-directory` files as the
  container plans and runs on their result); never in parallel with PLAN-03, PLAN-04 or PLAN-06. Before PLAN-11 and PLAN-07 (owner, 2026-12-08). **Shipped 2026-12-16** (landings/PLAN-17.md).
- **PLAN-18 to PLAN-20 (WS-07, tags and search)** — PLAN-18 documents only, after PLAN-01, may run beside a
  container plan (shares `doc/adr/` with PLAN-08: each takes the next free number); PLAN-19 after PLAN-18 and PLAN-07
  (same `GitPersonDirectory` and person entry files); PLAN-20 after PLAN-19 and PLAN-16, the end of the `git-forms`
  chain. PLAN-10 now also waits for PLAN-20, and PLAN-15 for PLAN-18 (their reads follow the convention).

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

## Open Defects

- **PLAN-14 left false documents and one requirement the code does not meet** (landings/PLAN-14.md, 2026-12-23): L3-1
  major, `git-forms/doc/extending.adoc:163-166,236-237` (the `Stages` index keeps the name; `gdr-title` is an annotation);
  L1-2, GDR-FORMS-15 against `OutputCheck.check`, which does not check `gdr.kind`; L3-2, the `Deadlines.Entry` Javadoc.
  **Routed 2026-12-23 (orchestrator, consolidating):** deliverable 7 of PLAN-15 (above the cap of six: small corrections
  of files it claims). `OutputCheck` gets the check; the requirement stays.
  [keep: open_item — retire when PLAN-15 ships]
- **PLAN-19 left a false finder claim and a test that cannot fail** (landings/PLAN-19.md, 2026-12-23): L3-3, a text
  criterion with an unpaired surrogate answers `OK` (`SearchText.java:57-66` against `Finder.java:32-34`); L2-2,
  `git-store` `PersonQueryTest:140-176` tests the double `TestPersonDirectory`; with L3-1, L3-2, L2-1, L3-5.
  **Routed 2026-12-23 (orchestrator):** the `git-directory` items are deliverable 4 of PLAN-26, L2-2 is deliverable 4 of
  PLAN-28, kept apart so the two plans stay disjoint.
  [keep: open_item — retire when PLAN-26 and PLAN-28 ship]
- **Owner questions from PLAN-14 and PLAN-19** (2026-12-23): (1) may a kind ever change its id (a former id in
  `kinds.yaml`, or a rule that it never does; #206 documents it as fixed once used); (2) the PLAN-14 inbound points D2 to
  D4 (reserve the prefix `gdr-`, `VerifyConfiguration`, `--validate`); (3) should `RepositoryReader.history` give a
  topological order (it walks by commit time; not reachable through library-written histories today, and it would remove
  the copy of the rule in `ListDocuments`); (4) the search fold of `git-directory` drops every combining mark, also the
  vowel signs of Indic and Thai scripts, so "रोम" matches "राम" (GDR-DIR-13 asks to ignore case and diacritics).
  [keep: open_item — retire when the owner has answered; put them through handle-open]

- **PLAN-11 left three majors in `git-store`** (landings/PLAN-11.md, 2026-12-22): R-1, an exception of
  `IndexContributor.reads` escapes the failure record (`StoreIndex.java:818`); L3-1, a document that keeps failing keeps
  every listener from its commits without bound (`StoreEvents.java:295-305` against GDR-STORE-10); L3-2, the usage guide,
  extending guide, design and Javadoc still say the exception "reaches a caller once". Three CodeRabbit threads on #204 are
  unresolved: they came at 19:15 on the merged head, the merge queue merged at 19:17.
  **Routed 2026-12-22 (operator):** a new **PLAN-28** (WS-05, 3 deliverables, after PLAN-19); L3-1 decided by the owner:
  **change the behaviour**, GDR-STORE-10 stays. PLAN-28 replies on and resolves the three threads.
  [keep: open_item — retire when PLAN-28 ships]

- **PLAN-25 L3-1: a listed path an ignore rule excludes is left out of the commit silently** (landings/PLAN-25.md,
  `git-core/.../worktrees/ListedPaths.java:272-275`): `commit` with `paths = [changed.txt, ignored.log]` answers `OK`
  without `ignored.log` (alone: `NOTHING_TO_COMMIT`); no refusal, Javadoc, design or test. Major under the
  `consolidating` profile, so it becomes a deliverable; no open staged plan claims `git-core/.../worktrees/`.
  **Routed 2026-12-22 (operator):** appended as **deliverable 7 of PLAN-24** (`corpus append-deliverable`, surface +5
  entries in `git-core` worktrees and documents, no overlap). PLAN-24 is above the cap of six on the operator's choice.
  [keep: open_item — retire when PLAN-24 ships]

> ↪ Archived to history.md § "plan-marshall's ledger worktree carried uncommitted messages of this epic (Open Defect, closed 2026-12-21)" — plan-marshall's #2171 carried them
- Closed (digest): none is open from the first epic; its findings are deliverables of the container plans — history.md:573-578.
- **PLAN-05's landing is incomplete** (`plan-05-timestamp-leftovers-007.md`, `landing-check`: `complete: false`, missing
  `unresolved_review_threads`, `review_body_findings_total`, `review_body_findings_handled`, all three sent as `unknown`
  because no lifecycle step records them). Reconciled: the re-read by `review-gate` gives 0, 0, 0 (handled not
  re-verified); nothing was lost, but a plan-marshall lane in this plugin version leaves these keys unknown. Folds
  recurrences of the same three keys. **Recurred with PLAN-02** (`plan-02-core-leftovers-014.md`: the same three keys
  plus `sonar_open_new_issues`, all `unknown`); re-read by `review-gate` for #137: 0, 0, 0, `merge_allowed: true`.
  **Recurred with PLAN-18** (`plan-18-tags-concept-011.md`: the same four plus `effort`); re-read by `review-gate`
  for #140 after the merge: 0 open threads, 1 review-body finding, 0 disposed, `merge_allowed: false` (the finding is
  minor and listed in the PR body).
  **Recurred with PLAN-22** (`plan-22-domain-terms-012.md`: the three keys plus `effort`); re-read by `review-gate`
  for #143 to #146: 0 open threads, one finding on #146 not disposed.
  **Recurred with PLAN-06** (`directory-leftovers-018.md`: `effort`, the three review keys and `sonar_open_new_issues`);
  re-read by `review-gate` for #156: 0, 0, 0, `merge_allowed: true`.
  **Recurred with PLAN-23** (`plan-23-signers-scoped-by-path-010.md`: `effort` and the two review-body counts; the lane
  now reports the thread count and Sonar); re-read by `review-gate` for #161: 0, 0, 0, `merge_allowed: true`.
  **PLAN-17 sent no landing** (`callback-failure-policy-rework-001.md`, kind `finding`: the plan ran outside the ledger from
  a handoff file); `review-gate` for #163 after the merge: 0 threads, 1 review-body finding (CodeRabbit, the
  `AnchorSchedule` Javadoc, true) not disposed, `merge_allowed: false`, and the pull request merged through the queue.
  **Recurred with PLAN-21** (`binary-content-streaming-008.md`: the three review keys `unknown`; plus the operator closed the
  functional review four times); `review-gate` for #166: 0 threads, 1 review-body finding not disposed, `merge_allowed: false`.
  **Recurred with PLAN-27** (`rb-27-jgit-8-java-25-001.md`, runbook lane: `landing-check` `complete: false`, `missing_keys: total_tokens`,
  written `unknown` by design; the operator read the usage by hand). The review-gate gap recurred too: 0 review-body
  findings for #184 and #186 against 4 declared and handled by the lane.
  [keep: open_item — recurs for every plan-marshall landing until the lane records them]

- **The `quality-gate` command does not run the profile `CLAUDE.md` names** (PLAN-22 candidate 008, checked
  2026-12-11): `architecture resolve --command quality-gate` gives `verify`, `CLAUDE.md` names `verify -Ppre-commit`. A
  plan can pass its gate without license headers and OpenRewrite having run. The operator decides which is right.
  **Recurred with PLAN-03** (candidate 042: its tasks and its gate ran plain `verify`, and `verify -Ppre-commit`
  rewrote files late). Two plans in a row.
  **Decided 2026-12-13 (owner): `verify -Ppre-commit` stays the gate; where a command omits it, the omission is
  documented so that nobody omits it.** Root cause found: the keys `build.maven.profiles.map.canonical=pre-commit:quality-gate`
  and `build.maven.profiles.mutating=pre-commit` are set in `.plan/marshal.json` and the enrichment does map `pre-commit`
  (checked: `enrich_maven_module` returns it as `quality-gate`, `mutating: true`, and the merged command is
  `verify -Ppre-commit -pl git-store -am`), but the resolver never asks for the enrichment: `_needs_profile_enrichment`
  (manage-architecture `_cmd_client_query.py:877-895`) compares the whole executable strings, which differ by the
  `--canonical quality-gate` and `--canonical verify` suffixes, so it returns False. `architecture resolve --command
  quality-gate` therefore still gives plain `verify` (checked after `discover --force`, 2026-12-13). Until plan-marshall
  is fixed: every staged spec except PLAN-04 and PLAN-06 (already running) carries the rule "run `verify -Ppre-commit`
  explicitly as the last task, commit what it rewrites, record the run"; at the analysis of PLAN-04 and PLAN-06 check
  that a `-Ppre-commit` run is recorded and what it rewrote. Candidate lesson for plan-marshall written (filed as
  `libraries-iteration-2-012`, PR #2131). **Checked 2026-12-14:** PLAN-04 ran the profile (four rewrite commits);
  PLAN-06 ran it too (candidate 007 shows its rewrites; the rewrite commits were not read). PLAN-23 ran it too (PR test plan: 3495 tests, no source rewritten; candidate -006 says its evidence had to be re-run after a rewrite). **Re-read 2026-12-16:** `architecture resolve --command quality-gate` still gives plain `verify`; PLAN-17's narrative states `verify -Ppre-commit` and `verify` green at `e5bd533b` (rewrites not read).
  [keep: open_item — plan-marshall defect; retire when the resolver returns the profile, then drop the spec lines]

## Watches

> ↪ Archived to history.md § "Decisions" — the remote branch `feature/plan-22-domain-terms` left by PLAN-22 was deleted on 2026-12-14 (history.md:557)
> ↪ Archived to history.md § "PLAN-01: the lane vocabulary has no value for a Claude-Code-direct plan (Watch, retired 2026-12-09)" — PLAN-01 shipped, the watch was retired, and no other plan of this epic is a direct run
> ↪ Archived to history.md § "PLAN-08: ADR-0014 D17 to D24 are not the owner's (Watch, closed 2026-12-21)" — the owner's confirmation of 2026-12-16 is in the ADR text (#178)
- **Six change requests for `git-core` from the client plan PLAN-PV-10** (`plan-marshall/pm-mcp-core`, sender
  `rb-pv-10-git-core-snapshot-migration`, messages 001 to 006, filed 2026-12-13 on the ledger branch and drained
  2026-12-13). Each names a gap and what it unblocks; the `git-core` side of every claim was read at `fa93308` and
  holds (evidence in the client repository is a lead): (1) a merge-base read (`CONFLICT` for unrelated histories,
  criss-cross tie-break stated); (2) a blame read on `RepositoryReader` with `BINARY_FILE` and `RANGE_REFUSED`;
  (3) `WorktreeStatus` with `conflicting` as its own set and `ignored` on request; (4) a commit of an explicit path
  set with its refusals; (5) `snapshot` with `SYMLINK` and `GITLINK` kinds and a path prefix; (6) `readFile` on any git
  directory, bare or not, and the outcomes `NO_COMMON_ANCESTOR`, `BINARY_FILE`, `RANGE_REFUSED`, `PATH_NOT_FOUND`,
  `UNAVAILABLE`. `doc/clients/pm-mcp-core.adoc` names such gaps as requests to this repository. They are features, not
  defects, so the `consolidating` profile does not make them deliverables of an existing plan; the operator staged
  them as **PLAN-25-git-core-client-gaps** on 2026-12-13 ("all as proposed"): WS-02, one container plan of `git-core`,
  six deliverables, no open dependency, overlapping PLAN-21 on `git-core`.
  **Retired 2026-12-22:** PLAN-25 shipped all seven requests (#199, landings/PLAN-25.md); the client deletes its local
  operations in its own repository.
> ↪ Archived to history.md § "PLAN-03: the requirement lines that needed the owner's word (Watch, closed 2026-12-21)" — GDR-STORE-13 carries the Source line (#179)
- **Audit-Notary still names `anchor.releases`** (`doc/specification/configuration.adoc:163`): the key is now
  `anchor.versions` and the old one is ignored silently, so an `anchor.releases: false` anchors every version.
  **Re-read 2026-12-16 (handle-open item 8, `cuioss/Audit-Notary` at `0c100d1`, read only):** still there, now at
  `doc/specification/configuration.adoc:242` and `:742`, listed as a library key that is "not configurable" and keeps its
  library default. The library key is `anchor.versions` (`StoreConfiguration.java:78`). So the harm is a document naming a
  key that does not exist, not a silently ignored setting an installation could reach.
  **Decided 2026-12-16 (orchestrator, handle-open item 8, proposal 1, confidence 70 against the operator's per-run threshold of 70):**
  one combined note for Audit Notary was drafted at `.plan/temp/audit-notary-carry-2026-12-16.md` (answer (c), the
  `writer.schedules()` call change, this key); the operator carries it; nothing is written into the other repository.
  [keep: owed_outside — the operator carries the note to Audit Notary]
- **`ConcurrentWritersTest` still flakes** (fixture teardown, PLAN-22 candidate 005; lesson `2026-11-22-21-001`).
  [keep: open_item — cause unknown, no plan carries it]
- **Work from PLAN-18 without a deliverable** (operator): GDR-STORE-25 (draft search), GDR-DIR-15 (tags on catalog
  entries) and the own tag write for bound entries (GDR-DIR-12). PLAN-19 holds six of six; the choice is a new plan or
  a PLAN-19 over the cap. Decide before PLAN-19 is emitted.
  **Decided 2026-12-16 (operator, handle-open item 9, proposal 1):** GDR-STORE-25 (draft search) became **deliverable 6 of
  PLAN-20** (appended in the same act, PLAN-20 now 6 of 6; surface +4 entries in `git-store`, no overlap); GDR-DIR-15
  and the own tag write of a bound entry became the new staged plan **PLAN-26** (WS-07, `tags-on-catalog-entries`, three
  deliverables, depends on PLAN-19). The requirement NOTE lines that say "implemented by PLAN-19" change when the
  plans ship (on the owner's word given here).
  [keep: open_item — retire when PLAN-20 and PLAN-26 ship]
- **Rotation: signatures of the moved catalog history** (landings/PLAN-18.md M2): ADR-0012 and GDR-GEN-8 move the
  catalog history into `content` by a rewrite that loses its signatures, and say nothing about verification there or
  about author names. Retire when the later rotation plan, outside this epic, has decided it.
  [keep: open_item — undecided, no plan in this epic]
> ↪ Archived to history.md § "PLAN-01: owner questions from PLAN-01's landing (Watch, closed 2026-12-21 by PLAN-07)" — PLAN-07 shipped and delivered the refusal order; the other four questions were decided 2026-12-16 (the lock-directory race stays the Watch below)
- **The JGit 7.8.1 lock-directory race on a shared `refs/drafts/<pseudonym>/` directory** (PLAN-01 landing, follow-up 5):
  in principle an `IOException` instead of `LOCK_FAILURE`. Not reproduced, no plan carries it; `ConcurrentWritersTest`'s
  flake is the nearest symptom and has an unknown cause.
  [keep: open_item — unreproduced; retire on a reproduction or a JGit fix]

> ↪ Archived to history.md § "PLAN-04: GDR-FORMS-13 and the person check go beyond the owner's Q3 (Watch, closed 2026-12-21)" — the design source phrase carries the confirmation (#180)
> ↪ Archived to history.md § "PLAN-06: PLAN-06 went beyond the owner's word in three places (Watch, closed 2026-12-21)" — GDR-STORE-3 carries the Source line (#177)
> ↪ Archived to history.md § "PLAN-03: pseudonym() of a pair without an entry (Watch, closed 2026-12-21 by PLAN-07)" — PLAN-07 shipped the refusal; its effect on Audit Notary's callers is the Watch "PLAN-07 went beyond its spec" below
- **Descriptor contracts D6 and D7 have no plan** (finding `data-contracts-ingestion-2026-12-14-001`): an advisory
  schema compatibility report (breaking `required`, property, enum and state changes between two revisions of a kind;
  a person decides, nothing is migrated per Q36) and a personal-data keyword (`"gdr-personal": true`, kept out of
  listings and logs, listed for an erasure request; the owner's data-protection decision). Stage them after PLAN-14 and
  PLAN-16, or record them in `owner-register.md`. D10 is owed an answer to Audit Notary (PLAN-15 carries the question).
  **Decided 2026-12-16 (orchestrator, handle-open item 12, on the operator's word "decide everywhere you have a
  recommendation"; confidence 60):** D6 and D7 are recorded in `owner-register.md` as owed facts and not staged: no plan
  has room (PLAN-14 to PLAN-16 are 6 of 6 or full) and D7's form is a data-protection decision of the owner. D10 stays
  owed to Audit Notary's inbox, carried by the operator beside the other three items
  (`.plan/temp/audit-notary-carry-2026-12-16.md` does not yet list it).
  [keep: owed_outside — the owner decides whether to build D6 and D7; D10 answer owed to Audit Notary]

- **PLAN-23 went beyond the owner's word in three places** (landings/PLAN-23.md L1-1, L1-2, 2026-12-15): the store refuses to
  push a commit of its own that it would hold (GDR-STORE-26 says itself that it is no owner decision), the edit of
  `general.adoc` and `git-core/doc/design.adoc` that makes `InCoreMerger.merge` return `FAILED` for trees the merger
  refuses (a behaviour change from a throw; the operator chose it in the plan, not in the ledger), and the breaking
  move of `fetchPeriodically` and `anchorPeriodically` to `StoreSchedules`. The operator carries two things to Audit
  Notary: the answer to question (c) (the store holds the branch before the offender; `usage.adoc`) and the call change.
  **Decided 2026-12-16 (operator, handle-open item 3, proposal 1): all three stand as the owner's decisions.** Follow-up named:
  the `Source:` note of GDR-STORE-26 (`doc/requirements/git-store.adoc:387-390`) still says the push refusal "is not one of
  those decisions" and now needs the confirmation of 2026-12-16 (a requirement line; not edited, awaiting the operator).
  **Done 2026-12-21:** the `Source:` note of GDR-STORE-26 says "The owner confirmed it on 2026-12-16." (#177, `fc7b5881`); only the
  Audit Notary carry stays owed.
  [keep: owed_outside — the operator carries answer (c) and the call change `writer.schedules().fetchPeriodically(...)` / `.anchorPeriodically(...)` to Audit Notary; the GDR-STORE-26 note is done]
- **PLAN-17's index failure handling is the owner's design, and costs two things** (landings/PLAN-17.md L3-1, L3-2, L1-3):
  a refresh that throws publishes nothing, so k new failing documents freeze the index and the listeners for k operations,
  each throwing to the author of an unrelated, already pushed write; and a recorded document is skipped silently while its
  blob ids are unchanged, so a transient contributor failure stays until the content changes or the index is reopened.
  Documented in `IndexContributor` and accepted as limit 4; no deliverable is staged. The operator decides: accept, or stage
  a bound on the freeze, a retry on a new commit of the source, and a log line for the skipped document.
  **Decided 2026-12-16 (operator, handle-open item 1, proposal 1):** the freeze of k operations stays (it follows from the
  no-broad-catch rule and the per-document decision); the permanent skip becomes **deliverable 6 of PLAN-11** (a new commit
  of the source retries the document once; one WARN names a skipped document), appended in the same act (PLAN-11 now 6 of 6).
  **Retired 2026-12-22:** PLAN-11 shipped deliverable 6 (#204); its retry on every commit opened L3-1, which PLAN-28 carries.
- **A lock-order cycle between a subscription lock and the index lock is not shown** (landings/PLAN-17.md L3-3):
  `ListenerDispatch.java:496` takes the subscription lock blocking inside `StoreEvents.emit` while a listener holding it may
  wait for the index lock, and a contributor that fetches holds the index lock and emits. Needs a run to show.
  **Routed 2026-12-16 (orchestrator, second handle-open, confidence 60):** an inbound note in PLAN-11's spec: the plan that
  edits `StoreIndex` tries to show the cycle with a timed test and reports the result; no locking change without a shown cycle.
  **Retired 2026-12-22:** the cycle was real (both threads parked after 41 s) and #204 fixed it: a thread that holds the
  lock of the indexes never waits for the lock of a subscription (`StoreIndexTest.listenerAndContributorThatFetchDoNotDeadlock`).
- **`Rfc3161ObtainTest.shouldNeverRenderToken` of `git-timestamp` is flaky** (landings/PLAN-11.md, run finding 8): one local
  run failed with a `ConcurrentModificationException` in `logTexts`, which iterates the live record list of the test log
  handler while a mock-server thread logs; `AGENTS.md` asks for `List.copyOf`. No plan claims `git-timestamp` tests; fold
  into the next plan that touches them.
  [keep: open_item — retire when a plan copies the list]

- **PLAN-07 went beyond its spec, and four points are the owner's** (landings/PLAN-07.md, 2026-12-21; none is a blocker):
  (1) the requirement GDR-DIR-17 (`doc/requirements/git-directory.adoc:318`) still says "losslessly" while the image
  strips location and camera metadata and a JPEG loses the JFIF thumbnail (the owner's decisions of 2026-12-20): the
  requirement line needs the owner's word, a documentation edit, not made. (2) Two new `@SuppressWarnings("java:S107")`
  at `GitPersonDirectory.java:1361` and `:2865` (the base had none): the owner's call, against the rule that a
  suppression is no workaround. (3) The public `PersonEntry.Member` record grew from 3 to 6 components
  (`PersonEntry.java:64`) and `StoreWriter.discardDraft` is new public API (`StoreWriter.java:285`): both are in the
  consumers' contract, neither is in the spec. (4) The refusal of `pseudonym` without an entry breaks a caller that wrote
  between `login` and `create`/`bind`; the application flow of Audit Notary was not read.
  **Answered 2026-12-21 (operator: "all ok"):** (1) to (4) stand as delivered. Follow-up named: the GDR-DIR-17 text
  "losslessly" no longer matches what the owner accepted (a requirement line, not edited, presented with the dated
  confirmation notes); the Audit Notary read of (4) stays with the carry note.
  **Done 2026-12-21:** GDR-DIR-17 now states what the module keeps and removes of a JPEG (#181, `7317207b`).
  [keep: owed_outside — the Audit Notary read of (4); the GDR-DIR-17 wording is done]
- **pm-mcp-core asks for an optional credential on `GitFetchCommitInput`** (`pm-mcp-core-providers-001`, archived
  2026-12-21; observed, no plan staged): PLAN-25 is 6 of 6, so a seventh deliverable or a new plan is the operator's
  decision.
  **Decided 2026-12-21 (operator: "make it seventh"):** deliverable 7 of PLAN-25 (see Decisions).
  [keep: open_item — retire when PLAN-25 ships]
<!-- end-condense-generation: 3 -->

<!-- condense-generation: 4 -->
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

Digest of generation 3 (condensed 2026-12-23); the full text is `history.md:825-869`.

- **PLAN-14, PLAN-19 shipped 2026-12-23** (#206 `22b0a23c`, #208 `a6b18dfc`): findings went to PLAN-15 (deliverable 7),
  PLAN-26 (deliverable 4), PLAN-28 (deliverable 4). PLAN-15 and PLAN-28 both claim `git-store` main sources and
  documents (10 shared paths), so they never run together; PLAN-26 shares only `AGENTS.md` with either. **PLAN-15 and
  PLAN-26 emitted 2026-12-23** (operator: "emit the next two"; PLAN-15 for the critical path). (history.md:827-830)
- **PLAN-26 shipped 2026-12-23** (#211 `c1d32a9e`, landings/PLAN-26.md): no functional defect, nothing routed.
- **PLAN-15 shipped 2026-12-23** (#212 `b78ba393`, landings/PLAN-15.md): no blocker; the draft gap of the state's right and
  the resume by another transition went to PLAN-16 (deliverable 8), two false statements of `git-store` to PLAN-28
  (deliverable 6).
- **PLAN-16 and PLAN-28 emitted 2026-12-23** (operator: "analyze, land and emit"); they share only `AGENTS.md`.
- **PLAN-28 shipped 2026-12-23** (#218 `8f3aea01`, landings/PLAN-28.md): no blocker, no major; three false sentences of the
  `git-store` design and a narrow gap of the index retry went to PLAN-10 (deliverable 5).
- **PLAN-16 shipped 2026-12-23** (#220 `9a7e031a`, landings/PLAN-16.md): no blocker, one major (a listed transition that
  writes no commit escapes the four-eyes rule); it and four false statements went to PLAN-29 (deliverable 6).
- **PLAN-10** changes the same person and directory files as PLAN-07, PLAN-19 and PLAN-26: read it again at `main` before
  the emit; the same holds for the `git-directory` parts of PLAN-20 and PLAN-24. (history.md:848-850)
- **PLAN-10** runs after PLAN-09, PLAN-08, PLAN-07 (shipped) and after PLAN-16 and PLAN-20. (history.md:851, 865-868)
- **PLAN-25 L3-1** (a listed ignored path is left out of the commit silently) is deliverable 7 of PLAN-24; see Open
  Defects. (history.md:852-855)
- The Audit-Notary side of WS-06 is `handover-audit-notary.md`,
  carried by the operator to that repository's orchestrator; nothing is written there from this epic. (history.md:861-862)
- **PLAN-20** runs since 2026-12-24 (operator), end of the `git-forms` chain; PLAN-24 after PLAN-20. (history.md:865-868)
- **PLAN-30** (staged 2026-12-24) after PLAN-20, never beside PLAN-24, PLAN-29 or PLAN-10 (shared files).
- **PLAN-29** after PLAN-20 (document search, library index entry); never beside
  PLAN-24 (same `git-forms` files), in either order.
- Closed: shipped-plan sequencing digest (history.md:834); PLAN-27 Fable trial, shipped, usage read (history.md:835-847);
  PLAN-11, PLAN-21, PLAN-14 and PLAN-17 sequencing, all shipped, PLAN-12/13 retired (history.md:856, 858-860, 863-864).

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

## Open Defects

Digest of generation 3 (condensed 2026-12-23); the full text is `history.md:1247-1332`.

- **A four-eyes rule does not see a listed transition that writes no commit** (landings/PLAN-16.md M1), and five statements
  of the `git-forms` documents are false (M2 to M5). Deliverable 6 of PLAN-29. Decided (owner,
  2026-12-24): such a call is refused; a sign-off without edits gets a state of its own.
  [keep: open_item — retire when PLAN-29 ships]
- **A call may write files outside the directory of its document, and a deadline field cannot lie inside a part** (F-1, F-4 of
  PLAN-16's run; owner 2026-12-24: both are changed). PLAN-30.
  [keep: open_item — retire when PLAN-30 ships]
- **The index retry misses one case and three design sentences are false** (landings/PLAN-28.md F1, F2, F3, F5, F6).
  Deliverable 5 of PLAN-10.
  [keep: open_item — retire when PLAN-10 ships]
- **PLAN-25 L3-1: an ignored listed path is left out of the commit silently** (`git-core/.../worktrees/ListedPaths.java:272-275`):
  `commit` with `paths = [changed.txt, ignored.log]` answers `OK` without `ignored.log`. Deliverable 7 of PLAN-24
  (operator; above the cap of six). (history.md:1278-1284)
  [keep: open_item — retire when PLAN-24 ships]
- **Landing records are incomplete** (**decided 2026-12-23**, handle-open (12)) (since PLAN-05): lanes send review keys, at times `effort` and
  `sonar_open_new_issues`, as `unknown`; the `/land-spec` runs send `total_tokens` unknown by design (usage read by hand).
  `review-gate` counts 0 review-body findings where the runs handled 3, 4, 7 and 6 (#184/#186, #206, #208, #211; CodeRabbit's
  `actionable-findings-layout:v1` is not parsed). Reconcile by re-reading `review-gate` and the PR. (history.md:1288-1311)
  [keep: open_item — recurs for every landing until the lane and the gate record them]
- **`quality-gate` does not run `verify -Ppre-commit`** (**decided 2026-12-23, retired**: fixed in plan-marshall
  0.1.2313, see Decisions, handle-open 2026-12-23 (1)): `architecture resolve --command quality-gate` gives plain
  `verify`; owner 2026-12-13: `verify -Ppre-commit` stays the gate. Root cause in manage-architecture
  `_needs_profile_enrichment`; filed as `libraries-iteration-2-012` (PR #2131). Until fixed, staged specs carry "run
  `verify -Ppre-commit` explicitly as the last task". (history.md:1313-1331)
- Closed by PLAN-16 (#220): the right of a state for draft content and the resume by another transition (landings/PLAN-15.md
  L3-1, L3-2); the owner questions from PLAN-14 and PLAN-19, answered in Decisions, handle-open (3) to (8) (history.md:1261-1267).
- Closed by PLAN-28 (#218): the three majors of PLAN-11 and its three threads on #204 (history.md:1269-1276); PLAN-19 L2-2
  (history.md:1255-1260).
- Closed: plan-marshall's uncommitted ledger messages, carried by its #2171 (history.md:1286); nothing open from the first
  epic (history.md:1287).

## Watches

Digest of generation 3 (condensed 2026-12-23); the full text is `history.md:1333-1452`.

- **Audit-Notary names `anchor.releases`** (**decided 2026-12-23**, handle-open (13); now `:357` and `:896` at `82b73a8`) (`doc/specification/configuration.adoc:242`, `:742`, read at `0c100d1`); the
  library key is `anchor.versions` (`StoreConfiguration.java:78`). Note drafted at `.plan/temp/audit-notary-carry-2026-12-16.md`
  (answer (c), the `writer.schedules()` call change, this key); nothing is written into the other repository.
  (history.md:1353-1362)
  [keep: owed_outside — the operator carries the note to Audit Notary]
- **`ConcurrentWritersTest` still flakes** (**decided 2026-12-23**, handle-open (10)) (fixture teardown; lesson `2026-11-22-21-001`). (history.md:1363-1364)
  [keep: open_item — cause unknown, no plan carries it]
- **Work from PLAN-18:** GDR-STORE-25 (draft search) is deliverable 6 of PLAN-20; GDR-DIR-15 and the own tag write of a
  bound entry (GDR-DIR-12) shipped with PLAN-26; the requirement NOTE lines left name PLAN-20. (history.md:1365-1373)
  [keep: open_item — retire when PLAN-20 ships]
- **Rotation: signatures of the moved catalog history** (**decided 2026-12-23**, handle-open (11)) (PLAN-18 M2): ADR-0012 and GDR-GEN-8 move the catalog history
  into `content` by a rewrite that loses its signatures; nothing says how it is verified there. (history.md:1374-1377)
  [keep: open_item — undecided; the later rotation plan, outside this epic, decides it]
- **JGit lock-directory race on a shared `refs/drafts/<pseudonym>/` directory:** (**decided 2026-12-23**, handle-open (11)) in principle an `IOException` instead of
  `LOCK_FAILURE`; not reproduced. (history.md:1379-1382)
  [keep: open_item — unreproduced; retire on a reproduction or a JGit fix]
- **Descriptor contracts D6, D7 have no plan** (**decided 2026-12-23**, handle-open (5), (6), (14)) (`data-contracts-ingestion-2026-12-14-001`): D6, an advisory schema
  compatibility report between two revisions of a kind; D7, a personal-data keyword `"gdr-personal": true`. Recorded in
  `owner-register.md`, not staged. D10 (the `kinds.yaml` `x-` question; PLAN-15 carries it) is owed as an answer to
  Audit Notary's inbox, carried by the operator; the carry note does not yet list it. (history.md:1387-1397)
  [keep: owed_outside — D7 is PLAN-29; the operator carries the D10 answer]
- **PLAN-23 beyond the owner's word:** all three points stand as the owner's decisions (2026-12-16). Owed: the Audit Notary
  carry of answer (c) and the call change `writer.schedules().fetchPeriodically(...)` / `.anchorPeriodically(...)`.
  (history.md:1399-1410)
  [keep: owed_outside — the operator carries answer (c) and the call change to Audit Notary]
- **PLAN-07 beyond its spec** (**decided 2026-12-23, retired**: the read is done, see Decisions, handle-open 2026-12-23
  (2)): answered "all ok" 2026-12-21. Owed: the read of Audit Notary's application flow for the
  refusal of `pseudonym` without an entry (a caller writing between `login` and `create`/`bind` breaks).
  (history.md:1434-1447)
- Closed: the `Rfc3161ObtainTest` flake, fixed by PLAN-28 #218 (history.md:1428-1432); PLAN-14's false documents and the kind check of `OutputCheck`, fixed by PLAN-15 #212 (history.md:1249-1254);
  archived pointers (history.md:1335-1337, 1352, 1378, 1384-1386); the change requests of pm-mcp-core's client plan, shipped by PLAN-25
  #199 (history.md:1338-1351); PLAN-17 index failure handling and the lock-order cycle, fixed by #204, follow-on PLAN-28
  (history.md:1411-1427); the pm-mcp-core credential on `GitFetchCommitInput`, shipped as deliverable 7 of PLAN-25 #199
  (history.md:1448-1452).

<!-- condensed: history.md -->
<!-- end-condense-generation: 4 -->

<!-- condense-generation: 5 -->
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

Digest of generation 4 (condensed 2026-12-24); the full text is `history.md:1495-1525`.

- **PLAN-10 and PLAN-29 emitted 2026-12-24** (operator, question tool). They share `AGENTS.md`, `doc/README.adoc` and possibly
  `doc/requirements/general.adoc`, no code; the second to merge resolves the documents.
- **PLAN-30 and PLAN-24 follow, one at a time.** PLAN-24, PLAN-29 and PLAN-30 never run beside each other (same `git-forms`
  files, in any order), and PLAN-10 never beside PLAN-24 or PLAN-30 (same `git-store` files). PLAN-30 before PLAN-24: it is
  smaller and closes a gap (landings/PLAN-20.md M1).
- **PLAN-24** changes the text form of a link that PLAN-10's inbox carries: re-read it at `main` after both have landed.
- **PLAN-20 shipped 2026-12-24** (#224 `79ad6a6e`, landings/PLAN-20.md): no blocker, two majors; M1 and two statements went to
  PLAN-30 (deliverable 4), M2 to PLAN-29 (deliverable 7). It ends WS-07.
- The Audit-Notary side of WS-06 is `handover-audit-notary.md`, carried by the operator; nothing is written there from this
  epic. (history.md:1517-1518)
- Closed: the shipped-plan entries of PLAN-14, 15, 16, 19, 26 and 28 (history.md:1499-1511) and the sequencing of PLAN-10
  behind PLAN-07, 08, 09, 16 and 20 (history.md:1512-1514).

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

## Open Defects

Digest of generation 4 (condensed 2026-12-24); the full text is `history.md:1965-1999`.

- **A four-eyes rule does not see a listed transition that writes no commit** (landings/PLAN-16.md M1), with five false
  statements of the `git-forms` documents (M2 to M5). Deliverable 6 of PLAN-29. Decided (owner, 2026-12-24): such a call is
  refused; a sign-off without edits gets a state of its own. (history.md:1969-1972)
  [keep: open_item — retire when PLAN-29 ships]
- **One document that no longer matches its schema ends every tag search** (landings/PLAN-20.md M2). Deliverable 7 of PLAN-29.
  [keep: open_item — retire when PLAN-29 ships]
- **A call may write files outside the directory of its document, and a deadline field cannot lie inside a part** (owner
  2026-12-24: both are changed). PLAN-30. (history.md:1973-1975)
  [keep: open_item — retire when PLAN-30 ships]
- **`gdr-link`, `gdr-person` and `gdr-catalogs` on an array check nothing** (landings/PLAN-20.md M1). Deliverable 4 of PLAN-30.
  [keep: open_item — retire when PLAN-30 ships]
- **The index retry misses one case and three design sentences are false** (landings/PLAN-28.md F1, F2, F3, F5, F6). After the
  missed retry the index also reports itself current (re-grounding 2026-12-24). Deliverable 5 of PLAN-10. (history.md:1976-1978)
  [keep: open_item — retire when PLAN-10 ships]
- **An ignored listed path is left out of the commit silently** (PLAN-25 L3-1, `ListedPaths.java:272-275`). Deliverable 7 of
  PLAN-24 (operator; above the cap of six). (history.md:1979-1982)
  [keep: open_item — retire when PLAN-24 ships]
- **Landing records are incomplete:** the `/land-spec` runs send `total_tokens` unknown by design, and `review-gate` counts 0
  review-body findings where the runs handled some (#224: 5). plan-marshall's to fix; reconcile by re-reading `review-gate` and
  the PR. (history.md:1983-1987)
  [keep: open_item — recurs for every landing until the lane and the gate record them]
- Closed: the `quality-gate` command without the profile, fixed in plan-marshall 0.1.2313; `verify -Ppre-commit` stays the
  gate (history.md:1988-1992); what PLAN-16 and PLAN-28 closed (history.md:1993-1996); older closures (history.md:1997-1998).

## Watches

Digest of generation 4 (condensed 2026-12-24); the full text is `history.md:2000-2038`.

- **The carry note for Audit Notary**, `.plan/temp/audit-notary-carry-2026-12-16.md`, is complete and not yet carried: the key
  `anchor.versions` instead of `anchor.releases`, answer (c) and the call change `writer.schedules()` of PLAN-23, and the D10
  answer. Nothing is written into the other repository. (history.md:2004-2008, 2020-2028)
  [keep: owed_outside — the operator carries the note to Audit Notary]
- **`ConcurrentWritersTest` flakes** in its fixture teardown (lesson `2026-11-22-21-001`); at the next failure keep the log
  verbatim and stage the fix then. (history.md:2009-2010)
  [keep: open_item — cause unknown, no plan carries it]
- **Rotation: signatures of the moved catalog history.** ADR-0012 and GDR-GEN-8 move the catalog history into `content` by a
  rewrite that loses its signatures; nothing says how it is verified there. (history.md:2014-2016)
  [keep: open_item — undecided; the later rotation plan, outside this epic, decides it]
- **JGit lock-directory race on a shared `refs/drafts/<pseudonym>/` directory:** in principle an `IOException` instead of
  `LOCK_FAILURE`; not reproduced. (history.md:2017-2019)
  [keep: open_item — unreproduced; retire on a reproduction or a JGit fix]
- Closed: the work from PLAN-18, finished with GDR-STORE-25 in #224 (history.md:2011-2013); PLAN-07 beyond its spec
  (history.md:2029-2032); D7 is PLAN-29, D3, D4 and D6 are in `owner-register.md` (history.md:2020-2024); older closures
  (history.md:2033-2038).

<!-- condensed: history.md -->
<!-- end-condense-generation: 5 -->

<!-- condense-generation: 6 -->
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

Digest of generation 5 (condensed 2026-12-24); the full text is `history.md:2082-2098`.

- **PLAN-30 and PLAN-31 emitted 2026-12-24** (operator: "analyze, cleanup, condense and emit"; the split confirmed by question
  tool). They share only `AGENTS.md`: PLAN-30 stays in `git-forms` and the inbox module, PLAN-31 in `git-store` and `git-core`.
- **PLAN-24 is the last staged plan** and runs after both: it changes `git-store`, `git-forms`, `git-directory` and the messaging
  modules. Re-read it at `main` before the emit; its deliverable 1 asks the owner four questions.
- **PLAN-10 shipped 2026-12-24** (#226 `7f004e68`, landings/PLAN-10.md): no blocker, no major, six minors, to PLAN-30
  (deliverable 5) and PLAN-31 (deliverable 5). It ends WS-04.
- **PLAN-29 shipped 2026-12-24** (#225 `7169aa74`, landings/PLAN-29.md): no blocker, no major, three minors, to PLAN-30 and
  PLAN-31 (deliverable 4). It ends WS-05.
- The Audit-Notary side of WS-06 is `handover-audit-notary.md`, carried by the operator; nothing is written there from this
  epic. (history.md:2094-2095)
- Closed: the pairing of PLAN-10 and PLAN-29 and the landing of PLAN-20 (history.md:2086-2093); older entries
  (history.md:2096-2097).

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

## Open Defects

Digest of generation 5 (condensed 2026-12-24); the full text is `history.md:2545-2572`.

- **A call may write files outside the directory of its document, and a deadline field cannot lie inside a part** (owner
  2026-12-24: both are changed). Through such a file a listed transition can also go unrecorded (landings/PLAN-29.md m1).
  Deliverables 1 and 2 of PLAN-30. (history.md:2555-2557)
  [keep: open_item — retire when PLAN-30 ships]
- **`gdr-link`, `gdr-person` and `gdr-catalogs` on an array check nothing** (landings/PLAN-20.md M1). Deliverable 4 of PLAN-30.
  (history.md:2558-2559)
  [keep: open_item — retire when PLAN-30 ships]
- **One unreadable earlier version ends every due search of its kind** (landings/PLAN-10.md m6). Deliverable 5 of PLAN-30.
  [keep: open_item — retire when PLAN-30 ships]
- **A failed write of the applied-draft reference lets a later save repeat an old deletion** over another writer's change
  (landings/PLAN-29.md m3). Deliverable 4 of PLAN-31.
  [keep: open_item — retire when PLAN-31 ships]
- **An ignored listed path is left out of the commit silently** (PLAN-25 L3-1). Deliverable 3 of PLAN-31. (history.md:2563-2565)
  [keep: open_item — retire when PLAN-31 ships]
- **A held branch is verified in full on every fetch and save attempt, and `BranchHold` copies merge rules of `git-core`** (two
  majors of PLAN-23's landing). Deliverables 1 and 2 of PLAN-31.
  [keep: open_item — retire when PLAN-31 ships]
- **Landing records are incomplete:** the `/land-spec` runs send `total_tokens` unknown by design, the last two also `effort` as
  `not-named`, and `review-gate` counts 0 review-body findings where the runs handled some (#225 and #226: 7 each).
  plan-marshall's to fix; reconcile by re-reading `review-gate` and the PR. (history.md:2566-2569)
  [keep: open_item — recurs for every landing until the lane and the gate record them]
- Closed by the landing #225: the four-eyes rule and an unrecorded transition, and the tag search over an old document
  (history.md:2549-2554). Closed by #226: the index retry (history.md:2560-2562). Older closures (history.md:2570-2572).

## Watches

Unchanged since generation 4; its full text is `history.md:2000-2038`.

- **The carry note for Audit Notary**, `.plan/temp/audit-notary-carry-2026-12-16.md`, is complete and not yet carried: the key
  `anchor.versions` instead of `anchor.releases`, answer (c) and the call change `writer.schedules()` of PLAN-23, and the D10
  answer. Nothing is written into the other repository. (history.md:2004-2008, 2020-2028)
  [keep: owed_outside — the operator carries the note to Audit Notary]
- **`ConcurrentWritersTest` flakes** in its fixture teardown (lesson `2026-11-22-21-001`); at the next failure keep the log
  verbatim and stage the fix then. (history.md:2009-2010)
  [keep: open_item — cause unknown, no plan carries it]
- **Rotation: signatures of the moved catalog history.** ADR-0012 and GDR-GEN-8 move the catalog history into `content` by a
  rewrite that loses its signatures; nothing says how it is verified there. (history.md:2014-2016)
  [keep: open_item — undecided; the later rotation plan, outside this epic, decides it]
- **JGit lock-directory race on a shared `refs/drafts/<pseudonym>/` directory:** in principle an `IOException` instead of
  `LOCK_FAILURE`; not reproduced. (history.md:2017-2019)
  [keep: open_item — unreproduced; retire on a reproduction or a JGit fix]
- Closed: the work from PLAN-18, finished with GDR-STORE-25 in #224 (history.md:2011-2013); PLAN-07 beyond its spec
  (history.md:2029-2032); D7 is PLAN-29, D3, D4 and D6 are in `owner-register.md` (history.md:2020-2024); older closures
  (history.md:2033-2038).

<!-- condensed: history.md -->
<!-- end-condense-generation: 6 -->

## Watches closed by generation 6 (PLAN-18, PLAN-07, PLAN-29)

- Closed: the work from PLAN-18, finished with GDR-STORE-25 in #224 (history.md:2011-2013); PLAN-07 beyond its spec
  (history.md:2029-2032); D7 is PLAN-29, D3, D4 and D6 are in `owner-register.md` (history.md:2020-2024); older closures
  (history.md:2033-2038).

## PLAN-36 closed the two majors of PLAN-33 (#243)

- **A failed or stale state can still lose files in a commit of a working tree** (landings/PLAN-33.md M1, M2): a failure of the
  second `git.add()` in a sparse checkout restores nothing, and a stale registration of a linked tree leaves the changes below its
  path out of the commit with `OK`. Two majors; PLAN-36 carries both (running since 2026-12-25).
  [keep: open_item — retire when a plan carries M1 and M2]

## PLAN-34 closed the four-eyes findings, the restore and M3 of PLAN-24 (#249)

- **After a rollover the library does not hold three guarantees itself** (landings/PLAN-24.md M1, M2, M3): two entries of one alias
  can receive one number, a listing for the retention can be `OK` and empty for a repository that holds documents, and
  `VerifyFourEyes` exits 0 for versions it did not check when `--path` is missing or wrong (its one test of the option cannot fail).
  Three majors (operator, 2026-12-25): M3 is deliverable 7 of PLAN-34, M1 and M2 are PLAN-37.
  [decided 2026-12-25, handle-open (1): stays, owned by PLAN-34 (running) and PLAN-37 (staged); see Decisions]
  [keep: open_item — retire when PLAN-34 and PLAN-37 ship]
- **The same report: a pushed tag or a repeated finalize gets past the four-eyes rule**, an unsigned source hides behind a version, a foreign
  number is accepted.
  [decided 2026-12-25, handle-open (2): stays, owned by PLAN-34 (running); see Decisions]
  [keep: open_item — retire when PLAN-34 ships]
- **A restore can revert a published stage completion** (landings/PLAN-31.md M1). Deliverable 6 of PLAN-34.
  [decided 2026-12-25, handle-open (4): stays, owned by PLAN-34 (running); see Decisions]
  [keep: open_item — retire when PLAN-34 ships]

## The carry note for Audit Notary is carried (handle-open 2026-12-25)

- **The carry note for Audit Notary**, `.plan/temp/audit-notary-carry-2026-12-16.md`, is complete and not yet carried: the key
  `anchor.versions` instead of `anchor.releases`, answer (c) and the call change `writer.schedules()` of PLAN-23, and the D10
  answer. Nothing is written into the other repository. (history.md:2004-2008, 2020-2028)
  [decided 2026-12-25, handle-open (15): carried by the operator, closed; see Decisions]
  [keep: owed_outside — the operator carries the note to Audit Notary]

## Queue annotations settled up to the landing of PLAN-37 (2026-12-26)

- **PLAN-34 shipped 2026-12-26** (#249 `aa9d3b97`, landings/PLAN-34.md): one rule of what a version is, the completed finalize,
  `Source-Commit`, the unknown key, the restore, the unchecked versions; seven findings marked. No blocker; two majors by the
  orchestrator's rating (the leaf: minor), both appended to PLAN-37 on the operator's word; four minors in the record.
- **PLAN-38 shipped 2026-12-26** (#248 `09794847`, landings/PLAN-38.md): the ten medium findings of `git-core-transport.adoc`
  are fixed and marked; no blocker, no major, nine minors in the record. The rows of CORE-A-7 and CORE-A-8 in
  `doc/quality-report/README.adoc` (:254, :275) are marked by PLAN-40, deliverable 6, with the rows of PLAN-39.
- **PLAN-39 shipped 2026-12-26** (#250 `05207009`, landings/PLAN-39.md): MSG-1 to MSG-3, DIR-B-1, DIR-B-4, DIR-B-12 and TS-3
  are fixed and marked, the low DIR-B-2 with them; no blocker, no major, four minors in the record. The lane changed the
  channel SPI (`MessageChannel.deliver(Delivery, DeliveryReceipt)`, `DeliveryReceipt`) without asking the owner (m1).
- **PLAN-40 staged 2026-12-26** (the eight medium findings of `git-core-worktrees.adoc`, 6 deliverables): `git-core`
  worktrees and `git-testing` only; it also corrects `git-core/doc/usage.adoc:534-535`, marks the README rows of #248 and
  #250 and completes the `*Fixed:*` line of CORE-A-8. Beside PLAN-37 it shares `AGENTS.md` alone; never beside PLAN-35
  (7 paths). One question to the owner is written into deliverable 3 (what `releaseBranchReservation` may delete).
  Emitted 2026-12-26; it ran as `rb-40-working-trees-hold-their-claims`.
- **PLAN-40 shipped 2026-12-26** (#255 `5e1fbbf2`, landings/PLAN-40.md): the eight medium findings of
  `git-core-worktrees.adoc` are fixed and marked, the three corrections made. Two majors in `releaseBranchReservation`
  (M1, M2) go into PLAN-42 by the operator's word; six minors in the record.
- **PLAN-41 staged and emitted 2026-12-26** (DIR-A-2, DIR-A-3, DIR-A-4, DIR-A-8 of `git-directory-persons.adoc`, 5
  deliverables): `git-directory` and three concepts only; the sentence of `doc/requirements/git-store.adoc` and the Javadoc
  of `PersonDirectory` on an "unlinked" pseudonym stay for a plan after PLAN-37. One question to the owner is in deliverable 4.
- **PLAN-42 staged and emitted 2026-12-26** (M1 and M2 of landings/PLAN-40.md with m2, m3, m4; 4 deliverables): the worktrees
  of `git-core` only. PLAN-37, PLAN-41 and PLAN-42 share `AGENTS.md` alone; PLAN-35 waits for all three (9, 7 and 5 paths).
  **Both run since 2026-12-26** beside PLAN-37 (lanes `rb-41-persons-erasure-and-authors`, `rb-42-release-of-a-crashed-addition`).
- **PLAN-37 holds five deliverables since 2026-12-26**: M1 and M2 of landings/PLAN-24.md, the documents, and M1 and M2 of
  landings/PLAN-34.md. Emitted 2026-12-26 beside PLAN-39 (disjoint but for `AGENTS.md`). **It runs since 2026-12-26** (lane `rb-37-rollover-guarantees`). PLAN-35 waits for PLAN-37, PLAN-41 and PLAN-42.
  TS-1 (`AnchorVerification`, `git-timestamp.adoc`) can be planned now that PLAN-34 has landed.
- **PLAN-24 shipped 2026-12-25** (#236 `a865e7b9` and #242 `3bba92e3`, landings/PLAN-24.md): logical aliases, the path form of a
  link, the rollover; the owner answered the four questions. No blocker, three majors (M1, M2, M3) under Open Defects, four minors
  that stay in the record.
- **PLAN-34, then PLAN-35,** one at a time, since both change `git-store` and `git-forms`; both were re-read at `3bba92e3` (cleanup,
  2026-12-25). PLAN-35 asks the owner how large a tree may be.
- **PLAN-37** (M1 and M2 of landings/PLAN-24.md, 3 deliverables) follows PLAN-34; never beside PLAN-34 or PLAN-35. PLAN-34 holds seven
  deliverables, one above the cap, since M3 lies in the class its deliverable 1 rewrites (operator, 2026-12-25).
- **PLAN-34 runs since 2026-12-25** (lane `rb-34-versions-and-four-eyes`). **PLAN-38** (the ten medium findings of
  `git-core-transport.adoc`, 6 deliverables, two questions to the owner) was staged and emitted beside it on the operator's word
  "start another plan": it stays in `git-core` and shares only `AGENTS.md`. It leaves `doc/quality-report/README.adoc` to PLAN-34;
  its rows of CORE-A-7 and CORE-A-8 are marked later. Never beside PLAN-35.
- **Scope 3 since 2026-12-26** (operator: "make it n=3"). **PLAN-38 runs since 2026-12-25** (lane
  `rb-38-transport-holds-its-claims`). **PLAN-39** (seven medium findings: MSG-1 to MSG-3, DIR-B-1, DIR-B-4, DIR-B-12, TS-3;
  6 deliverables) was staged and emitted beside PLAN-34 and PLAN-38. It touches no source of `git-core`, `git-store` or `git-forms`.
  The operator accepted its overlap with PLAN-34 (`AGENTS.md` and `doc/concepts/data-protection.adoc`, the latter through the
  directory PLAN-34 declares). TS-1 stays out (`AnchorVerification` of `git-store`). It leaves `doc/quality-report/README.adoc`
  to PLAN-34. Never beside PLAN-35 (`git-directory`).
- **PLAN-36 shipped 2026-12-25** (#243 `e939632e`, landings/PLAN-36.md): M1 and M2 of landings/PLAN-33.md are fixed; no blocker, no
  major, five minors that stay in the record. The leaf rates one of them (a usage sentence on a half-removed linked tree) major.
- **PLAN-30 shipped 2026-12-25** (#227 `a6a79fed`, landings/PLAN-30.md): no blocker, no major, one minor that stays in the record.
- **PLAN-31 shipped 2026-12-25** (#229 `dd55ab74`, landings/PLAN-31.md): no blocker, one major (a restore can revert a published stage
  completion), to PLAN-34 deliverable 6.
- **PLAN-33 shipped 2026-12-25** (#234 `1f8415af`, landings/PLAN-33.md): the three high findings on working trees are fixed and marked
  in the report; no blocker, two majors (M1, M2) under Open Defects, seven minors that stay in the record.

## PLAN-37 closed the majors of PLAN-24 and PLAN-34 (#256)

- **After a rollover the library does not hold two guarantees itself** (landings/PLAN-24.md M1, M2): two entries of one alias
  can receive one number, and a listing for the retention can be `OK` and empty for a repository that holds documents. PLAN-37,
  deliverables 1 and 2. M3 of the same record is fixed by #249 (history.md, the heading below).
  [keep: open_item — retire when PLAN-37 ships]
- **Two majors of the merged PLAN-34** (landings/PLAN-34.md M1, M2; operator, 2026-12-26): before `main` exists a save commit can
  count as a version of another document, and `VerifyFourEyes` cannot pass after a rollover within one repository. PLAN-37,
  deliverables 4 and 5.
  [keep: open_item — retire when PLAN-37 ships]

## PLAN-42 closed the two majors of PLAN-40 (#260)

- **Two majors of the merged PLAN-40** (landings/PLAN-40.md M1, M2): a release leaves `<target>/.git.partial` and the same
  addition is `ALREADY_EXISTS`; a release deletes a repository in a submodule directory that `worktreeRemove` would refuse.
  PLAN-42 carries both (operator, 2026-12-26).
  [keep: open_item — retire when PLAN-42 lands]

## Queue annotations settled up to the landing of PLAN-35 (2026-12-27)

- **PLAN-37 shipped 2026-12-26** (#256 `2f05c866`, landings/PLAN-37.md): the majors of PLAN-24 (M1, M2) and PLAN-34 (M1, M2) are
  closed, deliverable 2 in part. No blocker; two majors the guides disclose go into PLAN-43 (operator); four minors with them.
- **PLAN-41 shipped 2026-12-26** (#259 `0e8a3cf7`, landings/PLAN-41.md): DIR-A-2, DIR-A-3, DIR-A-4 and DIR-A-8 are fixed and marked;
  no blocker, no major, three minors into PLAN-44. The "unlinked" pseudonym of GDR-STORE-19 and of the Javadoc of `PersonDirectory`
  went to PLAN-43, deliverable 4.
- **PLAN-42 shipped 2026-12-26** (#260 `23bd5ef4`, landings/PLAN-42.md): the two majors of PLAN-40 are closed; no blocker, no major;
  two sentences of the documents went to PLAN-43, deliverable 4.
- **PLAN-35 split and emitted 2026-12-26** (operator: "Split it, emit the rest now"): five deliverables in `git-core`, `git-store` and
  `git-forms`, five of the six open high findings. It shares two paths with PLAN-41 and the documents of `git-core` with PLAN-42, in other
  sections; the operator accepted that. It asks the owner how large a tree may be.
  **It runs since 2026-12-26** (lane `rb-35-one-bad-input-stops-nobody`).
- **PLAN-43 staged 2026-12-26** (M1 and M2 of landings/PLAN-37.md with m1 to m4, 4 deliverables; `git-store`, `git-forms`): after
  PLAN-35 (operator).
- **PLAN-44 re-cut and emitted 2026-12-26** (DIR-A-1, the sixth high finding, `DirectoryYaml`, the minors of PLAN-41; 4 deliverables;
  `git-directory`): read at `0e8a3cf7`. Its dependency on PLAN-35 was a buffer size and lines of the quality report; PLAN-43 completes
  those lines, so PLAN-44 shares `AGENTS.md` alone with PLAN-35 and PLAN-42. One question to the owner is in deliverable 1.
  Read again at `23bd5ef4`: no file it names changed. It has not started yet.


## PLAN-35 closed five of the six high findings on one bad input (#262)

- **The same report: one tree, commit, file or value stops or delays everybody**, and an unreadable person entry gives a second pseudonym.
  [decided 2026-12-25, handle-open (3): stays, owned by PLAN-35; see Decisions]
  Since the split of 2026-12-26 PLAN-35 carries five of the six findings and PLAN-44 the unreadable person entry (DIR-A-1).
  [keep: open_item — retire when PLAN-35 and PLAN-44 ship]

## Queue annotations settled up to the landings of PLAN-43 and PLAN-44 (2026-12-27)

- **PLAN-35 shipped 2026-12-26** (#262 `458e3c72`, landings/PLAN-35.md): five of the six high findings are fixed and marked; no blocker, two
  majors no document discloses, to PLAN-46 (operator, 2026-12-27).
- **PLAN-43 and PLAN-44 run since 2026-12-26** (lanes `rb-43-rollover-closing-and-listing`, `rb-44-unreadable-person-entry`); they share two
  text files, accepted by the operator.


## PLAN-43 closed the two majors of PLAN-37 (#268)

- **Two majors of the merged PLAN-37, disclosed by the guides** (landings/PLAN-37.md M1, M2): a repository can be closed at 0, so a number
  is given twice after a second rollover; a listing for the retention can be `OK` and leave documents out. PLAN-43, deliverables 1 and 2.
  [keep: open_item — retire when PLAN-43 ships]


## PLAN-44 closed the last high finding of the report (#266)

- **An unreadable person entry gives a second pseudonym** (DIR-A-1, the last open high finding of the report). PLAN-44.
  [keep: open_item — retire when PLAN-44 ships]

## Queue annotations settled up to the landings of PLAN-45, PLAN-46 and PLAN-47 (2026-12-27)

- **PLAN-44 shipped 2026-12-27** (#266 `1910dc2e`, landings/PLAN-44.md) and **PLAN-43 shipped 2026-12-27** (#268 `aab95b36`,
  landings/PLAN-43.md): no blocker, no major; the small points went into PLAN-46 (text) and PLAN-47.
- **PLAN-45 runs since 2026-12-27** (lane `rb-45-transfer-deadline-and-clone-owner`; the part of SEC-A-1 in `git-core`, SEC-A-2; 3 deliverables): two questions to the owner come before its code. The limit of the wait for the transport lock
  (`RepositoryGuard` of `git-store`) is left for a later plan.
- **PLAN-46 staged 2026-12-27** (M1 and M2 of landings/PLAN-35.md with the minors of PLAN-35, 43 and 44; 4 deliverables; `git-forms`, `git-store`); emitted
  2026-12-27 beside PLAN-45, whose overlap the operator accepted.
- **PLAN-47 staged 2026-12-27** (the name and the memberships of a bound entry can change; 4 deliverables; `git-directory`): the
  requirement of Audit Notary (#264), with what PLAN-44 left; emitted 2026-12-27.
- TS-1 (`AnchorVerification`, `git-timestamp.adoc`) can be planned; never beside PLAN-46.


## PLAN-46 closed the two majors of PLAN-35 (#276)

- **Two majors of the merged PLAN-35, disclosed nowhere** (landings/PLAN-35.md M1, M2): a refused match loses its place in the check of
  mandatory fields, so a finding names the wrong field, can show a key of a marked map or ends in an exception; the anchor notes are read
  with the limit of 200,000 entries and written without one. PLAN-46, deliverables 1 and 2.
  [keep: open_item — retire when PLAN-46 ships]

## Queue annotations settled up to the landing of PLAN-50 (2026-12-27)

- **PLAN-45 (#272 `9e72367a`), PLAN-47 (#275 `342a1c10`) and PLAN-46 (#276 `12ca8979`) shipped 2026-12-27** (landings/ of each): no blocker, no
  major. The points m1 to m3 of PLAN-45 went into PLAN-50, m1 of PLAN-47 into PLAN-49.
- **PLAN-48, PLAN-49 and PLAN-50 run since 2026-12-27**, emitted together (operator: all three; lanes `rb-<nn>-<slug>`): the anchoring (`git-store`, `git-timestamp`;
  STORE-E-1 to 6, 8, 9, 18 and TS-1; 6 deliverables), the workflow and the output (`git-forms`; FORMS-A-2, 3, 4, 7, 8, NEW-forms-a-1, FORMS-C-1
  to 5, SEC-C-1, DOCS-1; 6 deliverables), the malformed trees and the merge base (`git-core`; CORE-B-1, CORE-B-4 and a gap of #272; 4
  deliverables). They share `AGENTS.md` alone. PLAN-48 and PLAN-49 have six deliverables and stay whole: each has one module and one
  cause, and a second plan in the same package could not run beside it.

## Queue annotations settled up to the landing of PLAN-49 (2026-12-28)

- **PLAN-48 (#279) and PLAN-49 (#280) run since 2026-12-27** (lanes `rb-<nn>-<slug>`; `git-store` with `git-timestamp`, and `git-forms`). Both pull
  requests are open; they share `AGENTS.md` alone.
- **PLAN-50 shipped 2026-12-27** (#278 `75d29dbb`, landings/PLAN-50.md): no blocker, no major. The deadline through an HTTP proxy stays as documented
  (operator). m1, the reason the design of `git-core` gives for a cancelled negotiation, waits for the next change of that section.
- **PLAN-51 staged 2026-12-27** (operator: the draft expiry; STORE-B-1, 4, 5, 6, 7, SEC-B-6, SEC-A-7; 6 deliverables; `git-store`): it waits for
  PLAN-48, which works in the same package. It stays whole: one module, one cause.

## Queue annotations settled up to the landing of PLAN-48 (2026-12-28)

- **PLAN-48 (#279) runs since 2026-12-27** (lane `rb-48-anchoring-reports-what-it-finds`; `git-store` with `git-timestamp`): its pull request is open,
  the run answers review comments.
- **PLAN-49 shipped 2026-12-27** (#280 `e2351dfe`, landings/PLAN-49.md): no blocker, no major. m1, the repeated history reads of `VerifyFourEyes`,
  goes with SEC-B-4 and SEC-B-8. From PLAN-50, m1 of landings/PLAN-50.md waits for the next change of the design of `git-core`.
- **PLAN-51 staged 2026-12-27** (operator: the draft expiry; 6 deliverables; `git-store`): it waits for PLAN-48, which works in the same package.
- **PLAN-52 staged 2026-12-28** (operator: the schema limits; FORMS-B-3, B-4, B-6, B-18, SEC-C-3, SEC-D-3 and the low FORMS-B-5; 6 deliverables;
  `git-forms`): it shares `AGENTS.md` alone with PLAN-48 and PLAN-51. It stays whole: one module, one read of a schema.

## Queue annotations settled up to the landing of PLAN-51 (2026-12-28)

- **PLAN-48 shipped 2026-12-28** (#279 `98a600a9`, landings/PLAN-48.md): no blocker, no major. m1 waits for the next change of `LogMessages.adoc` of
  `git-store`, m2 goes with NEW-STORE-D-1. From PLAN-49, m1 goes with SEC-B-4 and SEC-B-8; from PLAN-50, m1 waits for the design of `git-core`.
- **PLAN-51 runs since 2026-12-28** (lane `rb-51-draft-expiry-and-leftover-locks`; the draft expiry; 6 deliverables; `git-store`): its claims were read again at `98a600a9` and hold.
- **PLAN-53 shipped 2026-12-28** (#285 `253cdd0e`, landings/PLAN-53.md): no blocker, one major, a false sentence of the page of duties; it is deliverable 5 of PLAN-54 with
  three minors. m4 and the infos stay in the record.

## Queue annotations settled up to the landings of PLAN-52, PLAN-54 and PLAN-55 (2026-12-29)

- **PLAN-51 shipped 2026-12-28** (#286 `9de2bd03`, landings/PLAN-51.md): no blocker, two majors in the draft expiry; both and four minors are in PLAN-55.
- **PLAN-52 runs since 2026-12-28** (lane `rb-52-schema-limits-and-personal-data`; the schema limits; 6 deliverables; `git-forms`).
- **PLAN-54 runs since 2026-12-28** (operator: LIB-1 comparison; WS-09; 5 deliverables; documents only): the comparison of the rollout page of `cui-workflow` with the library as
  built, the owner's decisions and one ADR. PLAN-51 changes `doc/duties.adoc` too, which its spec does not declare: whoever lands second takes `main` in.
  The plans with code for `LIB-1` follow from its landing message, after PLAN-52.
- **PLAN-55 is running since 2026-12-28** (operator: checked listing; 6 deliverables; `git-core`, `git-store`, two files of the others): the two majors of PLAN-51 with SEC-B-7 and STORE-C-2, and
  m1 of landings/PLAN-48.md and of landings/PLAN-50.md. PLAN-52 changes no file of `git-forms` it names (read in the diff of #289).

## Queue annotations settled up to the landing of PLAN-58 (2026-12-29)

- **PLAN-52 (#289 `1931f6d0`), PLAN-54 (#291 `065045aa`) and PLAN-55 (#293 `232b777d`) shipped 2026-12-29**, no blocker: four majors in the bound of the schema check, two inputs of the next engine plan, three majors in the reach
  of a damaged reference.
- **PLAN-58 runs since 2026-12-29** (operator; WS-09; 5 deliverables; `git-store`, `git-forms`): step 1 of ADR-0019, the first plan with code for `LIB-1`. The steps 2 to 5 (P-B to P-E in `inbox/archive/rb-54-workflow-engine-comparison/`) follow one after the other.
- The three run side by side (operator, on the overlap in documents): PLAN-56 and PLAN-58 share `SaveAttempt.java` and `CloneWrites.java` of `git-store`, all three `AGENTS.md`, `doc/duties.adoc`, the documents and the test package of `git-forms`. Whoever lands second takes `main` in.

## Open defects settled by cleanup and handle-open (2026-12-29)

- Closed by #227: foreign files and deadline pointers, formats on arrays, the unreadable earlier version. Closed by #229: the held branch, the
  ignored listed path, the repeated deletion in `git-store` (history.md:3115-3142).
- **The wait for the transport lock has no limit** (`RepositoryGuard` of `git-store`, the rest of SEC-A-1): a transfer now ends at a deadline, so
  a wait ends with it. No plan.
  [keep: open_item — staged on the operator's word]

## Queue annotations settled up to the landings of PLAN-56 and PLAN-57 (2026-12-30)

- **PLAN-58 shipped 2026-12-29** (#295 `fc890711`, landings/PLAN-58.md): no blocker, no major. Step 2 of ADR-0019 (P-B in `inbox/archive/rb-54-workflow-engine-comparison/`) can follow; it works in the files PLAN-56 and PLAN-57 change
  in `git-forms`. Its dependency resolves: `workflow-core` `0.1.0-SNAPSHOT` lies in the snapshot repository of Maven Central (read 2026-12-29, built 2026-12-27).
- **PLAN-56 runs since 2026-12-29** (operator; WS-08; 5 deliverables; `git-core`, `git-store`): a damaged reference stops its own branch or draft and no save of another user; with NEW-STORE-D-1, m2 of landings/PLAN-48.md and the minors of PLAN-55.
- **PLAN-57 runs since 2026-12-29** (operator; WS-08; 5 deliverables; `git-forms`): the bound of a schema check, the majors of PLAN-52.
- PLAN-56 and PLAN-57 share `doc/duties.adoc`, the module reference and documents of `git-forms`: whoever lands second takes `main` in.

## Queue annotations settled up to the landings of PLAN-59 and PLAN-61 (2026-12-30)

- **PLAN-56 shipped 2026-12-30** (#297 `5fb18937`, landings/PLAN-56.md): no blocker, two majors (Open Defects). NEW-STORE-D-1 is closed, and the plans that waited for it are free.
- **PLAN-57 shipped 2026-12-30** (#298 `ef119372`, landings/PLAN-57.md): no blocker, no major. The majors of PLAN-52 and FORMS-B-3 are closed.
- #300 `de07bbb9` (operator, outside the epic) moves `.plan/marshal.json` to plan-marshall 0.1.2367. No setting changes.
- **PLAN-60 and PLAN-61 run since 2026-12-30** (operator: "Visible faults + lost answer"; WS-08). PLAN-60 (6 deliverables): the majors of PLAN-56, STORE-C-1, C-3, C-4, the cost of `StoreIndex.open`. PLAN-61 (5): STORE-A-1, NEW-STORE-A-1, STORE-A-5, STORE-A-9, the verification of a signature by commit id. They share `StoreWriter`, `ExplicitSave` and documents of
  `git-store`; both touch files of `git-forms` that PLAN-59 rewrites (`TransitionRunner`, `TransitionSave`, `TransitionStep`) and do that part last.
- **PLAN-59 runs since 2026-12-29** (operator: engine step 2; WS-09; 6 deliverables; `git-forms`, two readers of `git-messaging-inbox`): step 2 of ADR-0019. Its branch has two commits and has taken in #297 and #298 (read 2026-12-30); no pull request yet.

## PLAN-61 closed the verification by commit id (#305)

- **No signature can be verified by commit id** (landings/PLAN-53.md, the open question of SEC-B-5): `SignatureVerification.verify` takes a reference and does not tell
  which commit it walked from, so a verification before a finalize is no proof; `doc/duties.adoc` says so. Either such a call or a setting that refuses a finalize
  over an unverified commit is the owner's. No plan.
  [decided 2026-12-29, handle-open (3), operator: a verification by commit id, no setting; staged 2026-12-30 as deliverable 4 of PLAN-61]
  [keep: open_item — retire with its landing]

## Queue annotations settled up to the landings of PLAN-60, PLAN-62 and PLAN-63 (2026-12-31)

- **PLAN-59 shipped 2026-12-30** (#302 `6267af63` and #307 `978046c2`, landings/PLAN-59.md): step 2 of ADR-0019. No blocker, one major (Open Defects). Steps 3 to 5 are free, one after the other.
- **PLAN-61 shipped 2026-12-30** (#305 `4cbf983f`, landings/PLAN-61.md): no blocker, no major. STORE-A-1, NEW-STORE-A-1, STORE-A-5 and STORE-A-9 are closed; a signature can be verified by commit id.
- **PLAN-60 runs since 2026-12-30** (WS-08, 6 deliverables), open as #308. Its branch has taken in #302, #305 and #307 (read 2026-12-30), so the overlap with PLAN-59 and PLAN-61 is settled.
- **PLAN-62 and PLAN-63 run since 2026-12-30** (operator: "CI checks + engine step 3"). PLAN-62 (WS-08, 5 deliverables): the major of PLAN-59, SEC-B-4, SEC-B-8, m1 of PLAN-49, m1 of PLAN-58. PLAN-63 (WS-09, 5): step 3 of ADR-0019. They share `TransitionGuards.java` and documents of `git-forms`; PLAN-63 shares `TransitionRunner.java` with PLAN-60.
- #306 `2bf0201d` (operator, outside the epic) changes the skill `/land-spec` and moves the build server to 0.1.2369.

## PLAN-60 closed the empty answer after an open that could not check main (#308)

- **After an open that could not check `main`, the library answers "there is nothing" as a success** (landings/PLAN-56.md M1, major): the open takes the branch out of the clone, and the person directory, the catalogs, the index and an inbox then read as
  empty; only `StoreWriter.branchFaults()` tells. Decided by the operator on 2026-12-30: the deletion stays and becomes visible, see Decisions.
  PLAN-60, deliverable 1.
  [keep: open_item — retire with the landing of PLAN-60]

## PLAN-60 closed the calls that end at the fault of another branch (#308)

- **Calls above `git-store` end at the fault of another branch** (landings/PLAN-56.md M2, major): `TransitionRunner`, `TransitionSave`, `PersonSave`, `Inbox` and `OpenMessages` call `writer.fetch()`, which fails while any branch has a fault. GDR-STORE-26 promises otherwise.
  PLAN-60, deliverable 2.
  [keep: open_item — retire with the landing of PLAN-60]

## PLAN-62 closed the refusal of the clauses of an application (#310)

- **The checks for CI refuse every unit that holds a clause of an application** (landings/PLAN-59.md M1, major): `ListDocuments`, `VerifyOutput` and `VerifyFourEyes` read the standard dialect and end with `2`, while ADR-0016 tells the application to use such clauses.
  [decided 2026-12-30, handle-open (1); staged 2026-12-30 as deliverable 1 of PLAN-62]
  [keep: open_item — retire with the landing of PLAN-62]

## PLAN-60 closed the cost of opening an index (#308)

- **`StoreIndex.open` grows with the square of the documents that have a working branch:** 4.4 s for 1,000, 45 to 51 s for 3,000, measured by
  the run of PLAN-43 (landings/PLAN-43.md); in no finding of the report. The design states the growth and no numbers (`git-store/doc/design.adoc:4063-4066`). No plan.
  Cause: for each working branch the refresh lists every file of the whole collection and then keeps one document (`StoreIndex.java:985`, `files` and `contribute`).
  [decided 2026-12-29, handle-open (1); staged 2026-12-30 as deliverable 5 of PLAN-60]
  [keep: open_item — retire with its landing]

## Queue annotations settled up to the landings of PLAN-64, PLAN-65 and PLAN-66 (2027-01-02)

- **PLAN-60 (#308 `adf5c0f9`), PLAN-62 (#310 `851da60b`) and PLAN-63 (#311 `f4d10738`) shipped 2026-12-30 and 31**, no blocker, no major (landings/ of each). The majors of PLAN-56 and PLAN-59, five medium findings and step 3 of ADR-0019 are done.
- **PLAN-64, PLAN-65 and PLAN-66 were emitted 2026-12-31 and run, confirmed 2027-01-01** (operator: "All three"). PLAN-64 (WS-09, 6 deliverables): step 4 of ADR-0019, the review. PLAN-65 (WS-08, 6): STORE-A-2, A-3, A-4, B-2, B-3, D-2, NEW-CORE-B-1, SEC-B-2. PLAN-66 (WS-08, 5): the cost of `VerifyAnchors`, STORE-D-3, TEST-2, m2 and m3 of PLAN-60, m1 and m2 of PLAN-59.
  They share documents; PLAN-65 and PLAN-66 share the test package of `git-store`, PLAN-64 and PLAN-66 that of `git-forms`. TEST-2 is split between PLAN-64 (the rows on `TransitionStep`) and PLAN-66.
- Waiting minors: none without a plan. m2 of landings/PLAN-54.md, m1 of landings/PLAN-62.md and m1 and m4 of landings/PLAN-63.md go with PLAN-64.
- **After these three, no medium finding of the quality report is without a plan.** Candidates: step 5 of ADR-0019 after PLAN-64; the ADR for a later repository that anchors the subjects of an earlier one.

## The medium findings of the quality report are planned and landed (#314, #315, #317)

- **10 medium findings of the report carry no `*Fixed:*` line at `f4d10738`, and no high one is open** (counted 2026-12-31 over
  `doc/quality-report/`; operator, 2026-12-25: after the high ones). All have a plan: STORE-A-2, A-3, A-4, B-2, B-3, D-2, NEW-CORE-B-1, SEC-B-2 in PLAN-65, STORE-D-3 in PLAN-66, TEST-2 in PLAN-64 and PLAN-66.
  [decided 2026-12-25, handle-open (5): stays; the next group is staged on the operator's word when a slot is free; see Decisions]
  [keep: open_item — retire with the landings of PLAN-64, PLAN-65 and PLAN-66]

## PLAN-66 closed the cost of VerifyAnchors (#315)

- **`VerifyAnchors` reads the notes of every notes commit**, so its time grows with the square of the number of proofs, and a repository whose
  anchor notes are full stays full: each checkpoint it still makes has no proof (landings/PLAN-46.md; the usage guide of `git-store` states
  both). Whether a later repository of the alias may anchor the subjects of an earlier one is the owner's. No plan.
  [decided 2026-12-29, handle-open (4), operator: both; the cost staged 2026-12-31 as deliverable 1 of PLAN-66, the later repository with an ADR of its own; see Decisions]
  [keep: open_item — staged on the operator's word]
