envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:06:18Z

# Candidate lesson: GeneralName comparison did not follow the RFC 5280 rules for mailbox and URI names

Source plan: plan-26-git-timestamp-hardening. Review-bot findings 15b074 (CodeRabbit, PR #88, `TimeStampTokens.java:533`, fixed by TASK-8) and 5461c4 (`TimeStampTokens.java:670`, fixed by TASK-10, commit 277c432). This took two review rounds.

## Defect

The `tsa` name check compared `rfc822Name` and `uniformResourceIdentifier` values with `String.equals`:

- Round 1 (15b074): `tsa@EXAMPLE.ORG` did not match `tsa@example.org`, although RFC 5280 7.5 compares the domain without regard to ASCII case and the local part exactly. Likewise `HTTPS://TSA.EXAMPLE.ORG/rfc3161` did not match `https://tsa.example.org/rfc3161`: scheme and host compare without regard to case (RFC 5280 7.4, RFC 3986 6.2.2.1), while the path stays case-sensitive. TASK-8 fixed this narrowly: domain and scheme/host without regard to ASCII case, everything else exact, no further URI normalization.
- Round 2 (5461c4): the round-1 code compared `URI.getPort()`, so `:443` and `:0443` matched, although the specification and Javadoc require the raw port. TASK-10 compares the authority in its raw form, with the host without regard to case.

## Candidate rule

When implementing an RFC name-comparison rule, write the test matrix from the RFC clause first: one case per component (scheme, host, port, path, local part, domain), each with a same-value/different-case pair and a different-raw/same-parsed pair. Do not compare through a parsed accessor such as `URI.getPort()` where the specification says "raw". The parser normalizes away exactly the differences the rule must keep.
