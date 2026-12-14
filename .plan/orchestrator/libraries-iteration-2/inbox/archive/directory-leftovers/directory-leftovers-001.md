envelope_version=1
sender_type=plan
sender_id=directory-leftovers
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-14T12:07:42Z

# A new "nothing changed" early return skipped the checks of the write path

Source: PR #156 review by CodeRabbit, three findings, all fixed in 2426acaa:

- 3f38f7 (ExplicitSave.java:616): a save whose edits leave the tip's tree unchanged returned `Saved` before the core writer validated edit paths, so an invalid `Delete` path (e.g. `docs//old.md`) was accepted instead of `NOT_FOUND`.
- 68c6ad (ExplicitSave.java:682): `leavesTargetAsItIs` treated a `Delete` of a directory path as a change, so an unchanged save still wrote, signed and pushed a commit with the same tree.
- 2c3dd9 (PersonSave.java:368): the unchanged branch in `PersonSave` returned `Saved` without the attestation check, so an attestation missing a required trailer passed where it used to be `MALFORMED`.

Defect pattern: TASK-023 (code-review fix "write no commit when a save leaves the tip's tree unchanged") added a shortcut before the normal write path. The shortcut re-decided "unchanged" by its own predicate and skipped the validation (path checks, attestation check) that the write path performs, and its predicate did not match the write path's semantics for directories. Neither the plan's own code review nor its tests caught it; the external bot did.

Candidate rule: when adding an early return that answers "no-op success", run the same validations as the full path first (share the checker, e.g. `InCoreWriter.checkPaths`, `StoreWriter.checkAttestation`), and test the shortcut with the inputs the full path refuses (invalid path, directory path, attestation missing a trailer).

Modules: git-store (ExplicitSave), git-directory (PersonSave).
