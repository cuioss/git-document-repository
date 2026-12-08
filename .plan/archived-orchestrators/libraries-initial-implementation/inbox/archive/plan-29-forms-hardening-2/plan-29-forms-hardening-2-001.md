envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:42:17Z

# Candidate lesson: remote comparison key kept an explicit default port

Source: review-bot finding 982900 (coderabbit, PR #92, KindConfiguration.java:301), resolution fixed (TASK-9).

Observation: when java.net.URI rejected a remote, the fallback in `KindConfiguration` kept an explicit default port in the comparison key, so `https://git.example/team/my repo.git` and `https://git.example:443/...` got different keys although `RemotePolicy` treats them as one origin. Two kinds for the same repository and collection were accepted.

Fix applied: the key is derived from `URIish` (the parser `RemotePolicy.permits` uses) for every remote, and the default port is dropped in every branch.

Possible rule: key a remote with the same parser the admission policy uses, never with a second parser whose failures take a different branch.
