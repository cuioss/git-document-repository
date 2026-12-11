envelope_version=1
sender_type=plan
sender_id=plan-22-domain-terms
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T08:26:30Z

## `ConcurrentWritersTest` still flakes in fixture teardown

The phase-5 sweep failed once on `ConcurrentWritersTest.tenWritersWithOwnClones`
(`DirectoryNotEmptyException` under `objects/pack` while the `LocalRemote` fixture deleted its
temporary remote). The same tree had passed minutes before, and `git-testing` was unchanged
against `main` (finding 6b0a69, held as not caused by this plan). Lesson 2026-11-22-21-001
already records the class as flaky, so the cause is still open.
