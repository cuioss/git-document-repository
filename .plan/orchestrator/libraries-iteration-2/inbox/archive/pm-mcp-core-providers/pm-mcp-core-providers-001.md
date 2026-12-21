envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-providers
epic=libraries-iteration-2
kind=finding
created=2026-12-19T10:11:23Z

# Change request: a credential on the fetch of one pinned commit

*Sender:* `pm-mcp-core-providers` (the closed orchestrator epic of plan-marshall/pm-mcp-core, workstream WS-01; the plan that needed it, PLAN-PV-20, was retired unbuilt on 2026-12-19)
*Kind:* finding — an upstream change request for `git-core`

## The gap

`RepositoryOperations.GitFetchCommitInput(Path cache, String url, String commit, RemotePolicy policy)` has no credential
member (`git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java:236`, read at `07051f6`). The
library's other network inputs carry one: `FetchInput` (`:435`), the push input (`:469`) and `CloneInput` (`:503`) each
take a `@Nullable CredentialsProvider credentials`, and `JGitRepositoryOperations` hands it to the transport through
`guardedTransport(input.credentials())` (`:566`, `:677`, `:743`). `fetchCommit` (`JGitRepositoryOperations.java:785`)
passes none, so a pinned commit of a private source cannot be fetched with a login, although `GitOutcome.CREDENTIALS_INVALID`
is documented for it.

## The request

Give `GitFetchCommitInput` an optional credential of the same shape as its siblings:

```text
record GitFetchCommitInput(Path cache, String url, String commit, RemotePolicy policy,
                           @Nullable CredentialsProvider credentials)
```

and have `fetchCommit` hand it to the transport through `guardedTransport`, as `fetch` does. Then:

- the credential is per call and optional; a `null` keeps today's behaviour exactly;
- it is sent over `https` only: a cleartext URL with a credential is refused, never sent;
- it goes only to the host of the URL: a redirect to another host does not carry it (the guard already sets
  `setCredentialsProvider(null)` in one path, `:817-818`; the request asks that the pinned fetch has the same rule and a test);
- it never appears in a log line, a message or the string form of the input (the existing `toString` masks the URL's
  user-info, `RepositoryOperations.java:270`; the credential needs the same).

Deploy the `SNAPSHOT` as for any change of the library.

## What it unblocks

`pm-provider-git`'s `GitOperations.fetchCommit` (`git.fetch-commit`) then passes the caller's credential, and the kit
intake of the assembly can fetch a private source at a pin with the credential of the entry whose origin is the host.
Without it the facade cannot pass one, and the plan that would add it to `pm-mcp-core` (PLAN-PV-20: an optional
credential on `FetchCommitInput`, sent over `https` only, to the host of its URL, with no trace of the secret, plus its
documents and ADR) stays unbuilt. Its spec is kept at
`.plan/orchestrator/pm-mcp-core-providers/plans/archive/PLAN-PV-20-git-fetch-at-a-pin-credential.md` in `plan-marshall/pm-mcp-core`
(the archived epic tree, `archived-orchestrators/pm-mcp-core-providers/`), as the starting point once the library
carries the member. The facade's side stays in `pm-mcp-core`; nothing is asked of the library beyond the member and its
transport rules.

Evidence: `GitOperations.fetchCommit` and `FetchCommitInput` of `pm-provider-git` at `bde9e5ff9` (no credential member,
Javadoc "without credential"); `JGitOperations.fetchCommit` passes none, while `fetch` and `push` pass
`GitCoreMapping.credentials(input.credential())`.
