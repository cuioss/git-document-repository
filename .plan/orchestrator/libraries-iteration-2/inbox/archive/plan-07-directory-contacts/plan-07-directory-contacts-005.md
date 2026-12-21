envelope_version=1
sender_type=plan
sender_id=plan-07-directory-contacts
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-21T13:41:50Z

# Candidate lesson 5/8: reviewers found input-format and hostile-input gaps one at a time, late

## What happened

The profile image (PNG, JPEG, WebP) and contact validation had gaps that reviewers found one per round, from 6-finalize through the review bot:

- JPEG metadata survived behind the first SOS: APPn between progressive scans, or a second image after EOI (074046, fixed TASK-013/014). The claim "location and camera metadata are removed" was false until then (c7b54a).
- A JFIF APP0 could hold a thumbnail. It was stripped after an operator decision (f7836b, loop-back 94ea5b).
- Stripping removed the ICC profile, the Adobe colour segment (4f0c23) and the orientation (52e93a). The orientation rebuild could then exceed the size limit (307267).
- A PNG with only IHDR/IEND and a WebP with only VP8X were accepted with no image data (1f257e). The VP8L dimensions after VP8X were not checked (d90758).
- The unchanged-image check ignored the file mode, so a symbolic-link path with the same blob counted as present (a8605f). The attempt view read symbolic-link entries that the published index leaves out (dbd770, TASK-41).
- A BOM before a YAML comment hid the comment, so the rewrite dropped it (cb4fe7).
- A catalog contact pattern with catastrophic backtracking could hold writeLock without bound, CWE-1333 (4231bf, TASK-33: a work-bounded character sequence). The dispatcher reports that contact values now refuse Unicode line separators. A zero-width regular-expression repetition remains a documented unbounded gap, and a review bot raised it twice.
- Capital sharp s was dropped from initials instead of folding to SS (3d0580).

## Evidence

Findings 074046, c7b54a, f7836b, 4f0c23, 52e93a, 307267, 1f257e, d90758, a8605f, dbd770, cb4fe7, 4231bf, 3d0580. Commits 9fb111a, f90aaf0, fab13859, b308d36f, 026a1700, 48cd6bfc.

## What to do differently

When a deliverable parses an untrusted byte or text format, the outline lists the hostile shapes before implementation and the tests cover each one: data after the first scan or end marker, a container without payload, nested dimensions that differ from the outer header, file modes other than regular file (symbolic links), a BOM, Unicode case folding and line separators, and a regular expression supplied by configuration (bound its work). State the metadata a stripper keeps on purpose (colour, orientation) as a decision, not as a later fix. A documented known gap should be stated where the review bot can see it, so it is not raised again.
