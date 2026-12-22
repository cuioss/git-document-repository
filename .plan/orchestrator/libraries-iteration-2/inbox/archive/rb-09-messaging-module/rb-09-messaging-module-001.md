envelope_version=1
sender_type=plan
sender_id=rb-09-messaging-module
epic=libraries-iteration-2
kind=landing
created=2026-12-22T13:19:11Z

```landing-facts
schema=landing-facts/1
plan_id=rb-09-messaging-module
epic=libraries-iteration-2
pr=#197
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=high
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
```

# Landing: PLAN-09 — module `git-messaging`

Pull request [#197](https://github.com/cuioss/git-document-repository/pull/197), merged through the merge queue on
2026-12-22 as `fcc5d737` (70 files, 6711 insertions, 174 deletions). One pull request, no split. The worktree is
removed, the branch `feature/09-messaging-module` pruned locally and on the remote, the main checkout is at `fcc5d737`.

## Deliverables

1. **Module skeleton — done.** `git-messaging/` with `pom.xml`, `module-info.java`, the layering edge
   `git-messaging` → `git-store`, the root `<modules>` entry, `DomainTermAbsenceTest`, `GitMessagingLogMessages` with
   its test. Native image: no metadata (no reflection, no resource, no channel provided to `ServiceLoader`).
2. **Model and API — done.** `MessageBody`, `CommunicationType`, `Messaging.open` and
   `Messaging.send(sender, attestation, recipients, body, types...)`, `DeliveryReport`, `MessagingOutcome` with
   `MessagingResult`, `SendReceipt`.
3. **SPI and mapping — done.** `MessageChannel` with the sealed `Delivery` (`Internal`, `External`), candidates or
   `ServiceLoader`, `messaging.channels`, the fallback along `messaging.fallback`, the address from the directory.
4. **Documentation — done.** `README.adoc` with the diagram `messaging-model-and-channels.svg`, `doc/design.adoc`
   (GDR-MSG-1 to 8 and GDR-NFR-3), `usage.adoc`, `extending.adoc`, `LogMessages.adoc`, the paragraph in `AGENTS.md`,
   the indexes, concept and module diagrams.

"Done when", at the head `ba4e70a4`:

- `verify` on the CI matrix: `build (25)`, `build (27)`, `build / sonar-build` and `build / conclusion` green.
  Locally `verify -Ppre-commit` (nothing rewritten) and `verify`, 4318 tests each.
- Every GDR-MSG requirement has a design section and a test.
- The four named tests: `MessagingFallbackTest.recipientWithoutRequestedTypeIsReachedByFallback`,
  `fallbackOntoRequestedChannelIsDropped`, `failedChannelDoesNotFallBack`, `emptyFallbackTurnsItOff`.
- The README shows the model as a diagram, rendered on the light and the dark background and inspected.
- Sonar at the head (analysed revision = head): 0 open issues, 0 hotspots; quality gate `OK`, coverage of new code
  100.0 %. Nothing dismissed.

## Hypotheses

- `git-messaging/` (HYPOTHESIS): confirmed, the directory did not exist and is new.
- `doc/requirements/git-messaging.adoc` (HYPOTHESIS): confirmed, it existed from PLAN-08 and is edited.
- The spec's surface is too small: the owner's decision D26 moved `TypedLink` to `git-store`, so the pull request
  also changes `git-store` (new type, GDR-STORE-28, `PersonDirectory` Javadoc), `git-forms` (three classes, one test,
  three documents), ADR-0014, two concepts, `general.adoc` and four diagrams.
- Deliverable 2 names `send(sender, attestation, body, types...)` "with no fallback": false against ADR-0014 (D3
  recipients argument, fallback). The spec says the ADR wins; implemented so.
- Premises read before building: `PersonDirectory.entry` named no outcome for an unknown pseudonym
  (`git-store/.../PersonDirectory.java:71-78`); `GitPersonDirectory.entry` answers a passed-on `NOT_FOUND`
  (`GitPersonDirectory.java:1006`) and `MALFORMED` for a text that is no pseudonym (`:988`).

## Findings

- **Sonar at the first head (`368e908a`): 39 open, gate `ERROR` on the reliability rating.** 35 × `java:S5778` in
  the tests (more than one throwing call in an `assertThrows` lambda), `S1845` (`ID` beside `id`), `S107` (eight
  constructor parameters of `Dispatch`), `S2583` (null check on a non-null type). All fixed in `ded2548e`; that fix
  left one `S8491` (a Javadoc comment above the wrong method), fixed in `1a091571`.
- **Order-dependent fallback (CodeRabbit, valid).** With two requested types on one channel, the type without a
  contact fell back to a second channel when the call named it first. Fixed: a requested type whose own channel
  serves the recipient is `DROPPED` in either pass. Three tests fail without the fix.
- **Defect of the review before the pull request.** A link template with a `%` without two hexadecimal digits passed
  `open` and failed at `send`. Fixed with tests that fail without it.
- **A fix of mine was itself incomplete.** The first text on sending again said an empty `messaging.fallback`
  excludes a second delivery over one channel; it excludes the one by fallback only. Corrected in `ba4e70a4` after
  CodeRabbit's second review.

## Decisions taken without asking

- A send to no recipient is `OK` with an empty list; a recipient or type named twice counts once; no type is
  `MALFORMED`.
- Direct deliveries of a recipient run before any fallback. A requested type whose own channel already serves the
  recipient is `DROPPED`, in the direct pass and in the fallback.
- One channel instance given twice to `open` is one candidate; two instances with one mapped id are `MALFORMED`.
- The mapping of `internal` names the channel that receives the sender's `Caller` and the `Attestation` (D25). The
  module does not tell an application-local channel from another; stated in GDR-MSG-3, D25 and the usage limits.
- Link template: must hold `{id}`, absolute and hierarchical, no user information, placeholders outside scheme and
  authority, no `%` without two hexadecimal digits.
- Subject: one line, not blank, no control character, no U+2028 or U+2029.
- `TypedLink.parse` in `git-store` returns a `StoreResult` (`MALFORMED`); `git-forms` keeps `INVALID` at the field.
- `SendReceipt` as an overload of `send`, after `SaveReceipt`. A send keeps no record of an earlier one.
- Package-private `Sender` record and the constant name `ID_FORM`, both for Sonar.
- One build with an explicit `--timeout 1200`, after `verify -Ppre-commit` ended as `timeout` under the learned bound.
- Review-body findings answered with a reason and no change: deriving the outcome table from the enum, deriving the
  layering include, one shared definition of the domain terms, documenting the move of `TypedLink` as a break
  (nothing is released).
- **Commits no reviewer saw:** `719dda24` (merge of `main`, `cui-java-parent` 2.0.2, one line of `pom.xml`) and
  `ba4e70a4` (text of `usage.adoc` and of the Javadoc of `SendReceipt`). CodeRabbit's last review covers up to
  `1a091571`; it is `review_complete_after_handling`.

## Questions asked

- Executor skew at setup (`skew`, executor 0.1.2310 against lane 0.1.2311): the user answered to ignore it and continue.
- The five owner questions of the spec, recorded as D25 to D29 in ADR-0014: attestation only with `INTERNAL`;
  `TypedLink` moves to `git-store`; own outcome constants; `DROPPED` with the chain ending; passed-on `NOT_FOUND` for
  an unknown pseudonym.

## Residue

- **Review gate figure differs.** `review-gate` reported `review_body_findings_total: 0`; CodeRabbit's two review
  bodies held 8 findings (my count), each answered in a comment on the pull request.
- **Sending again can deliver twice.** `send` takes no record of an earlier send; the application has to leave out
  the types whose channel a receipt reports as used. A follow-up could let `send` take an earlier receipt.
- **PLAN-10** (`git-messaging-inbox`) implements `MessageChannel` for `internal` and must read `Delivery.Internal`.
- **PLAN-24's spec** still names `TypedLink` as a `git-forms` type; it is `de.cuioss.git.document.store.TypedLink`.
  A consumer of the snapshot (Audit-Notary) changes one import and reads a `StoreResult`.
- `.plan/project-architecture/*` is not re-enriched for the new module.
- The learned build bound was too low for `verify -Ppre-commit` once the module existed (478 s against 507 s).
- Sourcery reviewed nothing: the change is above its line limit of 2,500 lines, although below 100 files. The
  runbook's split rule counts files only.
- The executor skew of the setup was not resolved by this run.
