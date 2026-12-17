envelope_version=1
sender_type=plan
sender_id=binary-content-streaming
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-17T12:05:49Z

# Upload-handle lifecycle was settled one review comment at a time

Component: git-store (Uploads, SaveAttempt, DraftExpiry, CloneOpening)

What happened: the lifecycle of an upload handle across a save was not designed for every push outcome up front. The review bots found the gaps one round at a time, and each one cost a fix task and a review round: a handle stayed reusable after a push that ended FAILED (CodeRabbit d5bd0b, TASK-25), then after one that ended UNREACHABLE (0ee088, TASK-29). NotSaved was taken as proof that nothing was pushed, and reopening brought back a retired handle (8c8bb4, 9e2965, TASK-26). The spent marker was kept after the draft expiry deleted its reference (bf531c, TASK-27). The code review also found an open BinaryContent that could no longer be read after the expiry repack (40745b).

Corrective rule: for a resource handle whose validity depends on a remote write, list every push outcome (OK, LEASE_REFUSED, REJECTED, FAILED, UNREACHABLE) and every lifecycle event (expiry, repack, reopen) in the design. State the handle's state after each one and test each one before the PR. An ambiguous outcome retires the handle.
