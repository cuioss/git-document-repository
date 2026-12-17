envelope_version=1
sender_type=plan
sender_id=binary-content-streaming
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-17T12:05:42Z

# Sonar S6539 on a facade class can force a public API split

Component: git-store (StoreWriter, ExplicitSave); Sonar rule S6539 (class import coupling, limit 20)

What happened: Sonar flagged StoreWriter and ExplicitSave with S6539 after the binary API was added to StoreWriter. TASK-21 was blocked: the rule counts same-package types named in declarations, and the public signatures of StoreWriter alone named 21, so no package-private split could get under 20. The operator chose to change the public API: upload, open, draft and newDraft with binaries moved from StoreWriter to a new public class Binaries (writer.binaries()). ExplicitSave was split into SaveAttempt. Both moves came back as unrequested_change findings in the later review rounds, and the extension-point documentation still named StoreWriter.upload (finding 1dc7e1).

Corrective rule: when a feature adds a new group of operations to StoreWriter or another facade near the S6539 limit, give the group its own entry type at design time (count the types its public signatures name), instead of adding methods and splitting after Sonar fails. When an API moves late, search the documentation for the old call before review.
