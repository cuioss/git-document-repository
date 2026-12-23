# Landing analysis: PLAN-14, document inspection

- Pull request: #206, merged through the merge queue as `22b0a23c` on 2026-12-22 (head `59932393`, 33 files, one PR).
- Run: `/land-spec`, Fable 5.2, call named no effort. Landing message `rb-14-document-inspection-001` (landing-check:
  complete except `total_tokens`).
- Review gate after the merge: `merge_allowed: true`, 0 unresolved threads; the last review came 35 minutes before the
  merge. The gate counted 0 review-body findings against the run's 3 (known gap).
- Plan profile: `consolidating`.

## Fidelity

| # | Deliverable | Met | Evidence (`git-forms/src/main/java/.../forms/`, main at `a6b18dfc`) |
|---|---|---|---|
| 1 | Name field of a kind (`gdr-title`) | yes, index part only partly (L1-1) | `SchemaChecks.java:136,280-283,500`, `FormSchema.java:267,352`, `Stages.java:217-219,237`; `NameFieldTest.secondTitleRefused` |
| 2 | Kind recorded in the document (`gdr.kind`) | yes, with L1-2 | written `StateMerge.java:79`, `DraftStaging.java:146`; refused `TransitionStep.java:702-703`, `Stages.java:214`, `Deadlines.java:169`, `Attachments.java:285-287`; `RecordedKindTest` |
| 3 | Listing tool `ListDocuments` | yes | `ListDocuments.java:176,380-391,424,462-475`; `ListDocumentsTest.listsBothKinds` |
| 4 | Decision and documentation | yes, with L3-1 | ADR-0008 `#identity-and-name` with the rejected alternative, GDR-FORMS-14 to 16, design, `usage.adoc#inspecting`; `extending.adoc` not updated |

Beyond the surface: `git-store/.../Ulid.java` (`time` public), the layout diagram, `doc/concepts/schema-driven-documents.adoc`,
ADR-0010. A revision written before `gdr.kind` existed reads as before (`Reserved.recordsNoOtherKind`, `Reserved.java:173-174`,
true when the key is absent), so no history read refuses a legitimate old revision.

## Three-layer analysis

One read-only leaf (level 3); the orchestrator re-read `git-forms/doc/extending.adoc:160-168,234-238`,
`doc/requirements/git-forms.adoc:236-248` and `OutputCheck.java:110-118`.

### L1 (spec)

- **L1-1 minor.** Only `Stages.contributor()` keeps the name; `Deadlines.Entry` (`Deadlines.java:477`) has none, and
  `StoreIndex.open` takes one contributor per collection, so an application on `Deadlines.due` needs a second index
  for names; no document says so. PLAN-20 merges the two entries.
- **L1-2 minor, false claim.** GDR-FORMS-15 (`doc/requirements/git-forms.adoc:244-245`): "A read of a document whose
  recorded kind differs from the kind of its collection must be refused as malformed". The public
  `OutputCheck.check(repository, revision)` (`OutputCheck.java:114`), built with a `Kind` that has an id, reads every
  document and does not check `gdr.kind`. The design excepts only `VerifyOutput`, which has no kind id. The run listed
  "`OutputCheck` does not check" as its own decision, against the requirement it wrote.

### L2 (tests)

- L2-1 minor: the branch read of the listing (`ListDocuments.java:386-391`, the `TYPE_FILE` comparison) has no
  negative test; the symbolic-link and too-large cases seed `main` only.
- L2-2 minor: the documented refusal of a history read of an older revision with another kind id (`Deadlines.holdsState`,
  `TransitionContext.enteredFrom`) has no test.
- L2-3 info: `firstCommitOfALongHistory` (`ListDocumentsTest.java:522`) asserts "three pages", the tool walks once.
- L2-4 info: `writesNothing` compares paths only. L2-5 info: detach onto a file of another kind, creation time of a
  numbered entry only `main` holds — untested.

### L3 (correctness and documents)

- **L3-1 major, false claim.** `git-forms/doc/extending.adoc:163-166` says each forms index contributor keeps "only"
  the state and the status per stage (for `Stages`); it now also keeps the name, possibly personal data (GDR-NFR-3),
  which a consumer reads this sentence for. `extending.adoc:236-237` says "the only keywords of `git-forms` are the
  annotation `gdr-split` and the formats `gdr-link` and `gdr-person`"; `gdr-title` is a second annotation. The file is
  not in #206.
- **L3-2 minor, false claim.** `Deadlines.java:470-471` says `state` is `null` when the file cannot be decoded or its
  `gdr.state` is no string; it is also `null` for a file of another kind (:169).
- L3-3 minor: `ListDocuments.firstCommits/changed/collect` (:462-513) repeat the private `walkHistory/changesPath` of
  `RepositoryReader` (`git-core`, :1407, :1433) — a second copy of the "commit changed a path" rule, against the owner's
  repository pattern. It needs a topological walk `RepositoryReader.history` does not offer.
- L3-4 info: `RepositoryReader.history` walks by commit time; not reachable as a defect through library-written
  histories (working and collection branches are linear; `Deadlines` and `enteredFrom` read from the tip). Needs an
  external merge or a recreated working branch with clock skew.
- L3-5 info: `Deadlines.due` names a file of another kind "cannot be read", not the `gdr.kind` detail; the
  `DocumentTransitions` Javadoc does not mention `gdr.kind`.
- L3-6 info: `ListDocuments --names <git-dir> <configuration-dir>` without the alias answers `MALFORMED kinds.yaml:
  missing file`, not the usage line.
- L3-7 info: `printable` does not escape format characters such as U+202E.
- L3-8 info: a misspelt `gdr-titel` is ignored (inbound point D2, left to the owner).
- L3-9 info: `AGENTS.md` "Both main classes read their files through `LocalFiles`" is loose (`kinds.yaml` goes through
  `KindConfiguration`).

## Conformance

No raw broad catch or throw; no new `LogRecord`; reads through `RepositoryReader` (with the copy of L3-3); no dependency,
no POM change; no test reads a repository document. Deviation: the run fixed "the id of a kind never changes once used"
as a lasting constraint without asking; documented and listed for the owner.

## Run report leads

Confirmed: the reserved block (`state`, `files`, `completion` in parts, `kind` added), the four paths beyond the
surface, the lasting kind id, the history order, `Attachments` refusing another kind, the silent unknown `gdr-*`, the
INFO record on standard error, the unreachable `LocalFiles` gap. Refuted: "decisions taken without asking contradict
nothing" (L1-2) and "documentation: met" (L3-1). Not checked: builds, Sonar, review counts.

## Routing (consolidating)

- **Deliverable:** L3-1, L1-2 and L3-2 (false claims) are appended to **PLAN-15** as one deliverable: `extending.adoc`
  states the name in the index and `gdr-title`; `OutputCheck.check` refuses a document of another recorded kind as
  GDR-FORMS-15 requires (the requirement stays); the `Deadlines.Entry` Javadoc names the other kind. PLAN-15 rewrites
  the `git-forms` sources and documents already; it goes to 7 deliverables, above the cap of six, because each part is a
  small correction of files it claims (rationale recorded in the decision log).
- **For the owner** (from the run's residue): whether a kind may ever change its id; inbound points D2 to D4 (reserve the
  prefix `gdr-`, `VerifyConfiguration`, `--validate`); whether `RepositoryReader.history` should give a topological order
  (would also remove the copy of L3-3).
- Residue, recorded here: L1-1 (PLAN-20 merges the entries), L2-1 to L2-5, L3-3 to L3-9.
- Run residue for `/land-spec`: builds under load need an explicit `--timeout` (`verify -Ppre-commit` 765 s bound, re-run
  with 1500); `test -pl git-forms -am` is unmeasured; the call carried no `effort=`; Sourcery's monthly allowance is used
  up until 2027-01-01.

## Metrics

Tokens unknown. 33 files, +2654 / −246.
