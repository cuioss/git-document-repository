envelope_version=1
sender_type=plan
sender_id=plan-22-domain-terms
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T08:29:58Z

## Host auto-backgrounding also hit the phase-5 builds

Adds a second surface to -004 (`pr wait-for-comments` moved to the background).

The leaf that ran the phase-5 closing checks reported that both whole-project `verify` builds
(Step 11b quality sweep, 300 s; Step 11c exit verify, 297 s) "ran past 180 s, and the host moved
each one to the background". It waited for the completion notices and read the results, so no
result was lost, but the synchronous-return contract for result-bearing builds was not held.

So the behaviour is not specific to `wait-for-comments`: any long call issued from a dispatched
leaf may detach at 180 s on this host. The remedy for -004 should cover build calls too.
