envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:06:09Z

# Candidate lesson: the tsa name was decoded again for every alternative name (quadratic work on a crafted proof)

Source plan: plan-26-git-timestamp-hardening. Review-bot finding fea718 (CodeRabbit, PR #88, `TimeStampTokens.java:531`), resolution `fixed` by TASK-8 (commit 56988ba).

## Defect

In `namesSigner`, `sameName` copied the token's `tsa` name (`name.content()`) and decoded the copy again for every same-type `subjectAltName` entry of the signer certificate. The cost grows with name size times entry count, and both fit inside the 1 MiB proof limit. Example from the finding: a 256 KiB name against 1,000 DNS SANs copies about 250 MiB. One crafted proof whose signature verifies could cost a verifier tens of seconds of CPU.

## Fix

The `tsa` name is decoded once per check, before the loop, and the decoded value is compared against each entry. Behaviour is the same for every name form. A test uses a large name against many short alternative names.

## Candidate rule

In verification code over untrusted input, hoist decoding of loop-invariant values out of loops over attacker-sized collections. A size bound on the input (here 1 MiB) does not bound the work done inside nested loops.
