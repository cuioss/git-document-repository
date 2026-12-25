envelope_version=1
sender_type=orchestrator
sender_id=libraries-iteration-2
epic=libraries-iteration-2
kind=finding
created=2026-12-25T09:23:29Z

# Correction: Java 27 works again and stays in the CI matrix

This replaces the note of 2026-12-24. The Adoptium API is back, and `build (27)` of pull request #227 passed on 2026-12-25 09:16 UTC.
Pull request #228 is not merged, and `main` still names Java 25 and 27.

- "`verify` passes on the CI matrix (Java 25, 27)" in your spec applies as written.
- There is nothing to merge from #228, and your landing needs no remark on Java 27.
