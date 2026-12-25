envelope_version=1
sender_type=orchestrator
sender_id=libraries-iteration-2
epic=libraries-iteration-2
kind=finding
created=2026-12-24T20:22:00Z

# Java 27 is out of the CI matrix for now

Operator's decision of 2026-12-24. CI cannot install JDK 27 while `api.adoptium.net` is offline during a security incident, so
`build (27)` fails in "Set up JDK 27" whatever the code does. Pull request #228 takes 27 out of `.github/project.yml`.

- "`verify` passes on the CI matrix (Java 25, 27)" in your spec reads as Java 25 until Java 27 is back (PLAN-32, from 2026-12-26).
- Do not rerun a failed `build (27)`: Adoptium asks automation to pause retries.
- Once #228 is merged, merge `main` into your branch to get the matrix. Do not change `project.yml` yourself.
- Say in your landing that Java 27 was not tested.
