envelope_version=1
sender_type=plan
sender_id=plan-24-git-core-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T09:16:24Z

# Q-Gate (outline): survey claims and the survey population did not match the code

Source: Q-Gate outline findings fe1e6f (false premise, warning) and 9c9b97 (under-coverage of deliverable 6, warning), 3-outline, both taken into account, plan-24-git-core-hardening.

## Record

- fe1e6f: the overview said no git-core test applied `HermeticGitConfigurationExtension`. A content search showed `RedirectEndToEndTest` already carried `@HermeticGitConfiguration`.
- 9c9b97: the criterion "every git-core and git-testing test class that reads the host configuration carries @HermeticGitConfiguration" implied all 36 test classes, but the survey and mutate lists covered 17. The fix listed all 19 missing classes.

## Candidate lesson

An outline claim of absence ("no test applies X") and a criterion of the form "every class that ..." both need a content search over the whole population, done before the outline is written, with the result in the outline. The survey list must be derived from the module's file inventory (`architecture files --module`), not picked by hand.
