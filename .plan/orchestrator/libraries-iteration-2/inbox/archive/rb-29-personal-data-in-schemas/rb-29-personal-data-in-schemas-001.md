envelope_version=1
sender_type=plan
sender_id=rb-29-personal-data-in-schemas
epic=libraries-iteration-2
kind=landing
created=2026-12-24T16:28:21Z

```landing-facts
schema=landing-facts/1
plan_id=rb-29-personal-data-in-schemas
epic=libraries-iteration-2
pr=#225
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2312
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

# Landing: PLAN-29 personal data in schemas

Pull request #225, merged through the merge queue as `7169aa74` on 2026-12-24. Worktree removed, branch
`feature/29-personal-data-in-schemas` pruned locally and on the remote, `main` pulled.

## Deliverables

1. Requirement and concept: done. GDR-FORMS-21 is new, GDR-FORMS-11 and -20 are extended, ADR-0017 is new; the six owner
   decisions are in the requirements and in `data-protection.adoc`.
2. The keyword `gdr-personal`: done. `FormSchema.personalLocations()` and `personalFields(data)`; the package-private
   `SchemaFields` finds the fields from the structure of the schema. Tests `PersonalDataTest`.
3. Values shown nowhere: done. A marked name is in no listing and no index entry; a finding in a marked field names no
   undeclared key. Tests `ListDocumentsTest`, `TransitionSecretsTest`.
4. Search: done. `DocumentQuery.withPersonalData()`, `DocumentEntry.personalFields()`. Tests `DocumentSearchTest`.
5. Guides: done. `usage.adoc`, `extending.adoc` (every keyword and format), `README.adoc`, `AGENTS.md`.
6. Four-eyes and the rules for every writer: done. (a) `FormsOutcome.NOTHING_RECORDED`, tests `FourEyesTest`; (b)
   `CloneReader.startCommit`, tests `StateRightOnDraftContentTest`; (c) to (e) the named statements are corrected.
7. Documents that no longer match their schema stay searchable: done, `DocumentSearchTest`.

Evidence at the final head `c95bb876`: `verify -Ppre-commit` green locally with nothing rewritten; CI green on Java 25 and
27; Sonar 0 open findings, quality gate OK, coverage of new code 95.2 %. The tests of deliverable 6 and of every defect
a reviewer found were seen failing before the fix.

## Hypotheses

- PLAN-16 deliverable 7 has landed: confirmed, `SchemaChecks.java:58` (`RESERVED_PREFIX`).
- PLAN-20 has landed: confirmed, `DocumentEntry`, `DocumentQuery` and `DocumentIndex` of #224.
- A message of the JSON Schema validator can quote a value: refuted, `SchemaValidator.java:72` and `:282`: its texts are
  never shown. What could show data was the JSON Pointer of a finding below a marked field; deliverable 3 covers it.
- `general.adoc` changes: confirmed, the outcome table names `NOTHING_RECORDED`.
- The copy of the spec in the main checkout is older (6 deliverables, 4 owner decisions; `spec_differ: true`). The copy
  of the orchestrator worktree (7 and 6) was implemented.

## Findings

- Own review by agents, in four passes: 11, 5, 6 and 1 findings; all fixed or documented.
- CodeRabbit: 4 inline findings and 7 in review bodies. The gate counted 0 body findings each time; the
  comments on the pull request are the record.
- Two defects outside the wording of the spec, in the merge of a save, could lose another writer's change; both fixed,
  each with a test: the base of the merge was read before the save held the draft (`overlappingSaveOfTheSameDraft`), and a
  draft without a common commit with the branch counted the other writer's fields as deleted
  (`draftWithoutACommonCommit`).
- Sonar: one finding (`java:S4449`), fixed.
- #226 landed while this pull request was open and git merged it without a conflict, but a test of
  `git-messaging-inbox` built `DocumentEntry` with one component less; adapted in the merge commit.

## Decisions taken without asking

- A pointer of a marked field ends at the object that holds a key neither `properties` nor `required` names.
- Where only a validation tells whether a schema applies, it counts as applied (the spec leaves the rule to the run).
- A mark at the root is allowed and covers the document. The `met-by` field of a deadline may be marked: the index holds
  whether it is set, not its value.
- `withPersonalData()` over kinds without any mark is `MALFORMED`, like a stage no searched kind declares.
- A mark that can mark no field is refused at parse. A mark in an unused `$defs` entry is accepted and not listed.
- A mark and a tag under two patterns are refused unless the literal starts of the patterns show that no key matches
  both. This can refuse a schema in which they never meet; declaring the names in `properties` avoids it.
- `NOTHING_RECORDED` applies to a listed transition on `save`. A listed `finalize` writes a version commit and is not
  refused; a save that only rewrites a stale generated output counts as recorded.
- The refusal is literal: a call repeated after its answer was lost is refused too. The usage guide says how to tell.
- A `distinct-from` that lists a transition on `intermediate-save` is `MALFORMED` at load. The spec does not ask for it.
- A draft without a common commit deletes nothing: a key its author removed stays until a further save.
- ADR-0017 is a new record; ADR-0006 was not enough for the decision.
- Five body findings of CodeRabbit were answered without a change of the code: the load refusal above (twice, once for
  `VerifyFourEyes` and `ListDocuments`), the pairs of patterns formed eagerly, the applied-draft reference (Residue) and
  the keyword list `SchemaFields.IN_PLACE` beside the one of `InPlaceCycles`.
- Executor 0.1.2312 and lane 0.1.2316 differ by 4, within the allowed 10.
- No commit is unseen: CodeRabbit reviewed `53d7c98f`, `1eb74c50` and the final head `c95bb876`. The spec asks for a
  review of the final head, so the run waited for it although `resolve` marks the reviewer complete after handling.
- Sourcery (optional) reviewed nothing: its quota is used up.

## Questions asked

None.

## Residue

- For the owner to confirm: the refusal of a repeated call after a lost answer, and the load-time refusal of a
  `distinct-from` over an `intermediate-save`.
- `git-store`, for a follow-up: when the write of `refs/applied/` fails for a kept draft and an older applied commit is
  still recorded, the next save counts its changes from that older commit, and an old deletion can be applied again over
  another writer's value (`SaveAttempt.setApplied`, `SaveTrees.changes`). The Javadoc of `setApplied` and the design of
  `git-store` (GDR-STORE-3) say the changes then count from the merge base, which holds only when no older applied commit
  is recorded. The spec keeps `git-store` untouched. Found by reading the code, not by a test.
- Runbook: an hourly limit of the required reviewer and a review of every final head cost about one hour per change of
  the head; an agent's check of the fixes before the push saved such a round.
- Runbook: a `main` that moves between the last review and the enqueue starts gates 1 and 3 to 5 again. With two plans in
  flight this happened once here.
- Runbook: a merge without a conflict can still not compile. The new module of #226 used a record this plan extended.
- Runbook: `review-gate` counted 0 of 7 body findings of CodeRabbit.
