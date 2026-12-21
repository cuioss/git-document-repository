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
