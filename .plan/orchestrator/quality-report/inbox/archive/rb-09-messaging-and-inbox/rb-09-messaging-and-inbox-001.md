envelope_version=1
sender_type=plan
sender_id=rb-09-messaging-and-inbox
epic=quality-report
kind=landing
created=2027-01-02T06:43:06Z

```landing-facts
schema=landing-facts/1
plan_id=rb-09-messaging-and-inbox
epic=quality-report
pr=#316
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2369
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
```

## Deliverables

One pull request, #316, merge commit 7dded25e; its runs on `main` (Maven Build, Scorecard) are green.

1. What messaging and the inbox refuse: done.
2. Missing tests: done.
3. Documents and Javadoc: done.

"Done when" at the head 1fa7840a:

- A pushed file with a `javascript:` link is returned by no query and stops no other message: `InboxQueryTest.leavesOutAFileNoSendWrites`, `InboxRotationTest.leavesBehindAFileNoSendWrites`, `InboxRemovalTest.keepsAFileNoSendWrites`, `MessageFileTest`. Seen to fail before the fix.
- A misspelt `fallback` stops the start and is named, the section `inbox` does not: `MessagingConfigurationTest`. Seen to fail before the fix.
- `verify` on Java 25 and 27: both checks passed.
- 43 files changed (limit 80).
- `verify -Ppre-commit`: 6976 tests, no failure, nothing rewritten at the head. An earlier run reindented `MessagingFallbackTest.java`, which lies in the footprint.
- Sonar at the head: 0 issues, 0 hotspots; coverage of new code 98.3 %.

## Findings

All 17 findings are fixed; none was not applicable, none is left.

- MSG-7: fixed. `MessageBody.refusal()` is public. `MessageFile.read` holds sender, body and link to the rules of a send.
- MSG-9: fixed. An unknown key of `messaging` is `MALFORMED`, `messaging.<key> is unknown`; `inbox` is accepted.
- MSG-13: fixed. `http` and `https` need a host.
- MSG-19: fixed. The three renderings hold the type only.
- MSG-17: fixed. All seven tests exist; each was seen to fail with the guard it covers removed.
- TEST-3: fixed for the class of this plan, `MessagingConfigurationTest`. The other 12 classes belong to other plans.
- MSG-4, MSG-6, MSG-8, MSG-10, MSG-12, MSG-15, SEC-C-9/1, DOCS-12, DOCS-20: fixed as text.
- MSG-11: fixed, with the test of `DROPPED` beside a failed channel.
- MSG-14: fixed. The owner decided that attachments are wanted (see Questions asked), so the documents say that and not "deferred".

## Hypotheses

- `MessageBody.refusal()` refuses no body an earlier send has written: confirmed by reading. `Messaging.send` asks it before any delivery, since the commit that brought the rule (fcc5d737, #197).

## Decisions taken without asking

- MSG-7, three cases. "Decode gives no message" alone would have made one pushed file fail every search of its inbox, against "stops no other message". So a file is a message, unreadable (`MALFORMED` as before) or foreign. A foreign file is left out of searches and rotations, and kept and counted by the retention.
- The schemes `javascript`, `vbscript` and `data` are refused by name: `javascript://%0aalert(1)` is absolute and hierarchical, so the rule of the spec let it pass.
- `Inbox.deliver` refuses a sender, body or link its searches would not return. The spec does not name this. Before it, a delivery with an invalid sender was saved and reported as made.
- The sender of a file is checked too. Without that, a very long sender could end a rotation or `markDone` with an exception (found by reading).
- The host rule reads the authority, not `URI.getHost()`, which is `null` for a name with an underscore.
- `DueNotifications.find(query, view)` is a new package-private method: no test could reach `MOVED` without it.
- The wording `<key> is unknown` follows `git-store` (#314).
- Merge held for PLAN-64 (#317) at the request of its session.
- Commits no reviewer bot saw in full: CodeRabbit reviewed 48ccc6d1. It skipped 412ab51c (the fixes of its own review and of Sourcery's) and the merges db7025d4 and 1fa7840a because of its hourly limit. Its review was complete and handled.
- Seven inline comments: three fixed (sender in `deliver`, wording of `DROPPED`, sources of the link rules), four declined with a reason (`file:` links, a host that does not parse, surrogates, a save during a due search).

## Questions asked

- MSG-14, are attachments of messages wanted? The owner: "Yes, wanted" (2027-01-02).

## Residue

- Attachments to messages are wanted and not built: they need a plan of their own. How a body names them and what a channel receives is open (`doc/concepts/messaging.adoc`, Open Questions).
- ADR-0014 D28 still says "already serves the recipient". It is the owner's decision text, so it was left.
- `doc/concepts/module-structure.adoc` still names plan numbers (PLAN-03, 07, 15, 16, 19). The spec does not name it.
- A misspelt key inside `messaging.inbox` is still ignored, as documented.
- Executor 0.1.2369, lane 0.1.2373: an allowed difference.
- Runbook: a value a test expects from the JDK has to be run on every Java version of the CI. One test named the error class Java 25 logs; Java 27 wraps it. It cost one push and one round of checks.
