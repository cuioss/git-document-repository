envelope_version=1
sender_type=plan
sender_id=plan-07-directory-contacts
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-21T13:41:35Z

# Candidate lesson 4/8: Sonar failed the CI gate with findings a local check could have caught

## What happened

At head b70df245, SonarCloud failed the pull request gate with 13 new-code findings. Most of them a local static check would have reported before the push:

- java:S3776 cognitive complexity: GitPersonDirectory confirmed (23) and save (16), ProfileImage JPEG walk (41) and Exif reader (21), Initials.assign (16). Findings 647983, ef4d33, 4f73bc, 92d923, c3b85d.
- java:S1192 duplicated literals (1f862e, 778d50, 720b8a). java:S2095 unclosed Formatter, a BLOCKER bug (ad0b9e). java:S6218 array in a record without content equals (c6077d). java:S1700 (c64ac5). java:S6485 (0425ec).
- java:S1130 on ExplicitSaveTest discardDraftPassesOnItsRefusals, which declared throws Exception but could not throw (9079e0, 90ba5d, 570bdb).

12 were fixed in code (TASK-31 to TASK-36). The dispatcher reports that a won't-fix on S1130 was refused by SonarCloud with HTTP 400, so that finding was also fixed in code: the declaration was removed, and the OpenRewrite recipe SimplifyTestThrows did not put it back (aa348403). A second Sonar round at the fix head raised 8 more findings: java:S3398 (methods to move into JpegWalk/WebpWalk, TASK-40) and java:S6878 (record pattern).

## Evidence

Sonar findings 647983, ef4d33, 4f73bc, 92d923, c3b85d, 1f862e, 778d50, 720b8a, ad0b9e, c6077d, c64ac5, 0425ec, 9079e0, 570bdb; second round 2e25b0, 0de92a, b96dc3, f0708a, 3302af, 90a46b, 5c9e6e, 77531e. Fix commits 026a1700, aa348403, 5452448a, 46c7c8ce.

## What to do differently

- Keep new methods under cognitive complexity 15 while writing them, especially byte-format parsers. Split a parser into a walker class with one method per segment kind from the start (the S3398 round shows the split had to move again).
- Close every Closeable such as Formatter in try-with-resources, and give a record with an array component content-based equals, hashCode and toString.
- A won't-fix on SonarCloud can be refused (HTTP 400). Plan on fixing in code. The AGENTS.md rule that a test method may declare throws Exception does not apply to a method that cannot throw at all.
