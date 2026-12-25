envelope_version=1
sender_type=plan
sender_id=rb-24-logical-aliases-and-path-links
epic=libraries-iteration-2
kind=landing
created=2026-12-25T20:22:09Z

```landing-facts
schema=landing-facts/1
plan_id=rb-24-logical-aliases-and-path-links
epic=libraries-iteration-2
pr=#242
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2319
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=13
review_body_findings_handled=13
sonar_open_new_issues=0
```

# Landing: PLAN-24 logical aliases, links in a path form, the rollover of an alias

## Deliverables

Two pull requests, split because the change passed the reviewers' limit of 100 files.

- **#236** (merged as `a865e7b9`, 100 files): deliverables 1 to 4 and the documents with new text. ADR 0018,
  GDR-STORE-30, GDR-STORE-31, GDR-FORMS-23, GDR-FORMS-24; `StoreRepository` with `path` and `from`,
  `RepositoryRegistry.repositories(alias)` and `current(alias, now)`; `TypedLink` in the path form
  (`<alias>/<kind>/<id>[/<name>/<id>]...`, `catalogs/<catalog>/<id>`), the colon form refused; `AliasDocuments`
  (`locate`, `documents()`), `LinkTargets` over the aliases, `RunningNumbers.earlier` with
  `Definition.continuing`.
- **#242** (merged as `3bba92e3`, 41 files): the rest of deliverable 5 (documents and comments of `git-directory`,
  `git-messaging`, `git-messaging-inbox`, two concepts, ADR 0010/0013/0014) and the option `--path <path>` of
  `ListDocuments`, `VerifyFourEyes` and `VerifyOutput`, a review finding of #236.

"Done when": `verify` green on CI (Java 25 and 27) for both; `LogicalAliasTest` (two aliases on one repository, an
overlap `MALFORMED` naming the position); `TypedLinkTest` and `TypedLinkCheckTest` (round trip, a malformed link
refused at its field); `AliasDocumentsTest.Rollover` and `AliasRolloverTest` (rollover, one link to both
repositories, the listing per repository); Sonar 0 open with the gate OK at both heads (`cec80fe5`, `a4fe5c20`).
No finding of `doc/quality-report/` was fixed by the plan.

## Hypotheses

The owner answered four open points on 2026-12-25: the colon form is dropped without migration and tags move too;
a link carries pairs only, no fragment; a rollover is resolved by the indexes and the counter continues; the
retention listing gives keys per repository and deletes nothing.

## Findings

- Review of #236 (CodeRabbit, two reviews): 10 threads and 11 body findings, all answered. Fixed among them: a
  listing or an earlier counter read from a branch behind its fetched tip is refused (`REFUSED`, `BEHIND`); a run of
  `/` in a local remote path; an empty `path`; a counter that is a directory; `notify` with catalog references.
- Review of #242 (CodeRabbit, one review): 4 threads and 2 body findings, all answered. Fixed: a kind whose
  collection the store reserves made `ListDocuments` throw; three wordings of the documents.
- `review-gate` reported 0 body findings for both pull requests; the 13 are my own count (11 and 2).
- Sonar findings fixed on the way: `java:S3077` (a `volatile` supplier, removed by the design), `java:S6218` (a
  record with an array), `java:S8491` (a Javadoc without a declaration), duplicated lines in the three main classes.
- Sourcery refused #236 for its size (optional reviewer).
- Executor and lane versions differed by the last number only: 0.1.2312 against 0.1.2317 at the start, 0.1.2319
  against 0.1.2322 at the end.

## Decisions taken without asking

- Rollover entries are flat entries of one alias with a day `from`; `find` gave way to `repositories(alias)` and
  `current`. The alphabet of a path is `[a-z0-9-]+` per segment. A collection name is unique per physical repository.
- The link template has the placeholder `{parts}`; a message file stores the link text; a team's `parent` is
  `catalogs/team/<id>`; `notify` accepts catalog references, and `catalogs` always starts one.
- Ids of a `PER_KEY` collection are no link ids. Search, deadlines and transitions answer per repository.
- `StoreReferences.fetched` is public; a hold is detected from the fetched references of the clone.
- The main classes take the path as an option, since they read no registry. The printed key stays
  `<collection>/<id>`, defined as the directory below the path of the alias.
- The split into two pull requests, and moving the `--path` option to the second when review fixes took the first
  above 100 files.
- Commits no reviewer saw (CodeRabbit's hourly limit; `review_complete_after_handling`): `15aab1e1` and `cec80fe5`
  in #236, `b7cbabed` and `a4fe5c20` in #242.
- #236 was enqueued without a second run of the gates after `origin/main` moved in `CLAUDE.md` and the land-spec
  skill only (no source).
- The body of #242 was brought up to date after its merge: the update before the enqueue failed on my parsing of
  `ci pr view`, and the enqueue ran anyway.

## Questions asked

Four, the open points listed under Hypotheses. None after that.

## Residue

- `Kind` has nine components (reviewer agent, left).
- Catalogs, persons and the inbox lie at the root of their repository only.
- `TransitionStep` reads a counter path that is a directory as an empty counter (unchanged, older than the plan).
- `doc/quality-report/git-directory-catalogs.adoc` still shows a reference in the colon form in the record of an
  earlier finding.
- Deleting an earlier repository of an alias needs a counter floor in the later one; documented as a procedure, not
  built.
- Runbook: see the last message to the user (build queue, `-Dtest` with commas, the body of `ci pr view`, Sonar rules
  outside the list).
