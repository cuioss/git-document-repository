envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:05:02Z

# Candidate lesson: architecture search with --plan-id before the verb was rejected

Source plan: plan-26-git-timestamp-hardening (signal: script-failure cluster, notation `plan-marshall:manage-architecture:architecture`).

## What happened

Two content searches in phase 5 were rejected by argparse with exit code 2 (`failure_kind=argparse_rejection`):

- 10:01:50Z: `architecture.py --plan-id plan-26-git-timestamp-hardening search --content --pattern 'clientBuilder|ProcessBuilder|AiaRetrievalProbe|toString\(\)'`
- 10:59:23Z: `architecture.py --plan-id plan-26-git-timestamp-hardening search --content --pattern 'static byte\[\] dnsName'`

The log detail records only the command line, not the parser message. Both calls put `--plan-id` before the `search` verb. The first pattern also used regex alternation. After the second rejection the leaf found the code with `git show` instead of the architecture inventory.

## Candidate rule

Before using `architecture search --content` with `--plan-id`, check the script's canonical-invocation block for where `--plan-id` goes, and whether it is accepted at all. Do not assume the router position that the `ci` script uses. Also check whether `--pattern` is a regex or a literal before passing alternation or escaped metacharacters. A follow-up should find out which of the two caused the rejection, because the log does not say.
