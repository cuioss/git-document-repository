envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:16:31Z

# Q-Gate (outline): verification command mislabelled as the canonical quality-gate

Source: Q-Gate outline finding 734c90 (deliverable 4, warning, taken into account), plan-24-git-core-hardening.

## Record

Deliverable 4's verification ran `maven run --command-args "verify" --canonical quality-gate`. The architecture-resolved quality-gate executable is `--command-args "verify -pl git-core -am" --canonical quality-gate`. CLAUDE.md names `verify -Ppre-commit` as the quality gate and `verify` as the full verify. The run-path truth guards read the `--canonical` label, so the arguments and the label must name the same canonical command.

## Candidate lesson

Copy verification commands from `architecture resolve` output verbatim, label and arguments together. Never pair a hand-written argument string with a canonical label. This repository has three different meanings of "quality gate" (CLAUDE.md, the architecture-resolved command, the pre-push step), which makes the mismatch easy to make.
