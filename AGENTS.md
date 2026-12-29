# AGENTS.md

Guidance for AI coding agents working in this repository. `CLAUDE.md` imports this file and adds the Claude Code
specifics.

## Project

`git-document-repository` holds base libraries for _Git as the Persistence of Versioned Documents_. An application
keeps users' versioned documents in a server-side Git repository, reached through JGit in memory, without working trees.

- Start at the documentation index [`doc/README.adoc`](doc/README.adoc). It lists the concepts (`doc/concepts/`), the
  decisions (`doc/adr/`) and the requirements (`doc/requirements/`). Each module's design is in
  `<module>/doc/design.adoc` (see _Documentation_).
- Read the concepts before changing the architecture.
- Plan before changing the module structure or adding a module: the order and the open decisions are in
  [`doc/concepts/module-structure.adoc`](doc/concepts/module-structure.adoc), the decisions in `doc/adr/`, and the open
  questions at the end of each concept.
- Every statement about an external product, standard or law cites the source it was checked against. Do not add
  unverified statements. Check a claim about a JGit API against its documentation or source before relying on it, and
  name the JGit version checked.

The application built on these libraries, Audit-Notary, lives in its own repository,
[`cuioss/Audit-Notary`](https://github.com/cuioss/Audit-Notary), with its documentation. Do not document the
application here: only the index [`doc/README.adoc`](doc/README.adoc) names it. Its documentation links into this one,
to concepts, requirements and module design documents only, so keep their addresses stable.

All modules are built as one Maven multi-module project (group `de.cuioss`, parent `cui-java-parent`). They are
released together and consumed separately.

| Module | Purpose | Depends on |
|---|---|---|
| `git-core` | Hardened repositories, results, transport, reading, in-core writing, compare-and-swap, merge, notes, linked working trees | - |
| `git-testing` | Generators and fixtures for tests | - |
| `git-store` | Repository registry, configuration, drafts, save, finalize, index, signing, anchoring, search contract | `git-core` |
| `git-forms` | Schema-driven documents: validation, layout, generated output, workflow, deadlines, links, numbering, tags, search | `git-store` |
| `git-timestamp` | RFC 3161 anchor provider (optional) | `git-store` |
| `git-directory` | Catalogs, tags and the person directory (optional) | `git-forms` |
| `git-messaging` | Message model, the call `send`, the channel SPI (optional) | `git-store` |
| `git-messaging-inbox` | The channel `INTERNAL`: an inbox per recipient, tasks and due notifications (optional) | `git-messaging`, `git-forms` |

[`doc/module-reference.adoc`](doc/module-reference.adoc) records per module its package, its entry types and the
behaviour of its calls, limits and refusals included. Read the section of a module before you change it. A change of a
module's behaviour updates its section there in the same pull request.

## Build checks

The build fails on a violation. The full description is in [`git-core/doc/design.adoc`](git-core/doc/design.adoc),
_Build Checks_.

- **Layering (GDR-GEN-1).** Three enforcer executions: `module-layering` (root `pom.xml`) bans a dependency between
  modules outside the module graph; `consumer-isolation` and `direct-dependency-isolation` (`git-core/pom.xml`) bound
  what `git-core` brings to a consumer.
- **Domain terms.** `DomainTermAbsenceTest` in every module asserts that no public type carries a domain term.
- **Native image (GDR-NFR-4).** What a module ships in `META-INF/native-image` is described in the section GDR-NFR-4 of
  its design document.
- **Exports.** Add an `exports` directive with the first public class of a package: javac rejects exporting a package
  that contains only `package-info.java`.

## Documentation

Requirements on top, design in the module. [`doc/README.adoc`](doc/README.adoc) records which file holds what and the
writing rules; follow it.

- A new requirement takes the next number of its group. A link to a requirement targets
  `doc/requirements/<name>.adoc#GDR-X-n`; a link to design text targets the module design document.
- No unit test reads or verifies a document of this repository, and none may be added (owner's decision of
  2026-12-04): such tests are unstable and cost more than they benefit. Documentation is checked by review, with no
  build step and no CI integration.

## Build

```bash
./mvnw clean verify                       # build and test everything
./mvnw test -Dtest=ClassName              # one test class
./mvnw test -Dtest=ClassName#methodName   # one test method
./mvnw -pl git-core -am verify            # one module with what it depends on
./mvnw -Ppre-commit clean verify          # quality gate, rewrites sources
```

The quality gate is `verify -Ppre-commit` (owner's decision of 2026-12-13): it stamps license headers and runs every
configured OpenRewrite recipe (modernisation, not only formatting), which rewrite sources. Run it as the last task of
every plan, review and commit what it rewrites and record the run. OpenRewrite runs at `process-test-classes`, after
compilation, so a run that rewrote sources did not compile or test them: run `./mvnw verify` again before committing
the rewrites. A rewrite of whitespace alone (`git diff -w` is empty, and no changed line lies in a string literal, a
text block or a resource file) is committed without a second build.

Build and test through Maven and JUnit only: do not call `javac` directly, and add no ad-hoc debug or verification
classes outside JUnit. CI builds on Java 25 and 27; the compile target is Java 25, which JGit 8.0.0 requires.

## Conventions

These follow the foundation code that moves here from its first client (see
[`doc/clients/pm-mcp-core.adoc`](doc/clients/pm-mcp-core.adoc)), so it can move without rewriting.

- **Modules.** Every module has a `module-info.java`; the automatic module name in the pom is
  `de.cuioss.git.document.<suffix>`.
- **Null safety.** JSpecify: `@NullMarked` per package, `@Nullable` where needed.
- **Results.** Expected outcomes are returned as results, not thrown as exceptions.
- **No broad catch or throw.** The owner's rule of 2026-12-07: "Catching / throwing a throwable / Exception /
  RuntimeException is always a bug if not in framework code. The plan needs to understand what can go wrong and
  document the corresponding exception."
  - It targets the raw types `Throwable`, `Exception`, `RuntimeException` and `Error` only. A specific type such as
    `IllegalStateException`, also as a wrapper of a checked exception, is not a broad throw.
  - Catch an expected failure by its specific type and return it as the module's result. Let every other exception
    propagate and document it.
  - The only framework exemption is `LocalRepositoryExtension` of `git-testing` (owner's decision of 2026-12-07).
  - A test method may declare `throws Exception` (owner's decision of 2026-12-16): the quality gate's OpenRewrite recipe
    `SimplifyTestThrows` rewrites a narrower clause back to it. This covers the `throws` clause of a test method only; a
    `catch` or a `throw` of a broad type in a test stays a bug.
- **Logging.** `CuiLogger` and one `LogRecord` holder per module.
- **Tests.** JUnit 5, `cui-test-generator` for test data and value ranges, EasyMock for doubles of simple functional
  contracts, ArchUnit (`com.tngtech.archunit:archunit`, test scope, plain JUnit 5 tests) for the rule on domain terms.
  A test that reads the records of the test log handler (`TestLoggerFactory.getTestHandler().getRecords()`) while
  another thread may still log, such as a thread of a mock server, reads a copy (`List.copyOf`): the list of
  `cui-test-juli-logger` 2.1.4 is a `Collections.synchronizedList`, which guards a copy and not an iteration.
- **Dependencies.**
  - Third-party dependencies stay out of the lower modules: a consumer of `git-core` alone pulls none of the
    dependencies of `git-store`, `git-forms`, `git-timestamp`, `git-directory`, `git-messaging` or
    `git-messaging-inbox`.
  - **Never add a dependency without the owner's approval**, JGit included.
  - A new module adds its allowed edges to the `module-layering` rule in its own POM, one `<include>` per edge (see
    `git-store/pom.xml`).
  - A new compile dependency of `git-core` goes into the `consumer-isolation` and `direct-dependency-isolation` rules of
    `git-core/pom.xml` only after the owner's approval; until then the build fails.
- **Documentation.** AsciiDoc; Javadoc on every public type and method.
- **License header.** Every source file carries it; `-Ppre-commit` maintains it. `inceptionYear` in the root pom must
  stay set, otherwise every run restamps all headers.

## Git Workflow

`main` is protected: direct pushes are never allowed, and the required check is `build / conclusion`.

1. Create a branch with a CI-recognised prefix: `git checkout -b feature/<name>` (or `fix/`, `chore/`).
2. Commit, then `git push -u origin <branch>`.
3. Open the PR: `gh pr create --repo cuioss/git-document-repository --head <branch> --base main --title "<title>" --body "<body>"`.
   Add the label `skip-bot-review` only when the review bots are not wanted.
4. Wait for the checks: `gh pr checks --watch`.
5. Handle every review comment. Fetch every page of both the inline comments and the review bodies, with
   `gh api --paginate repos/cuioss/git-document-repository/pulls/<n>/comments` and `.../pulls/<n>/reviews`; a finding
   in a review body counts as a comment.
   - Clearly valid and fixable: fix, commit, push, reply with the fix, resolve.
   - Disagree or out of scope: reply with the reason, resolve.
   - Not 100% sure: ask the user first. A plan run (step 6) decides instead, replies with its reason and reports it,
     unless the point is one of the real problems listed there.
   - Every comment gets a reply and is resolved.
6. Do not enable auto-merge. A plan run runs on its own until its pull request has landed (owner's decision of
   2026-12-20). That is a plan-marshall run, a runbook-lane run, or a session the user started to implement one staged
   orchestrator spec. It does not ask before merging: once the checks are green and every review comment is handled, it
   merges through the merge queue (`gh pr merge <n> --squash`, never with `--delete-branch` or `--admin`) and confirms
   that the pull request reads as merged. The review gate must allow the merge of the very head it enqueues, so it runs
   again after every change of the head and before a second enqueue: the pre-merge barrier of `branch-cleanup` in
   plan-marshall, `plan-marshall:runbook-lane:runbook_lane review-gate --pr-number <n>` in the other two. It pauses only for a real problem: a criterion it cannot meet as written, a
   rule that would have to bend, a decision that is the user's (a new dependency, a release setting, the dismissal of a
   Sonar finding), a required review it cannot obtain, or a failure it cannot fix. This never covers a pull request
   that changes `release.current-version` in `.github/project.yml`: merging it is a Maven Central release (see
   _Releases_) and goes through the release runbook only. Outside a plan run, merge only when the user says so.
7. Afterwards: `git checkout main && git pull`.

## Releases

Merging a change of `release.current-version` in `.github/project.yml` **is** a Maven Central release. The central
version-changed guard of `reusable-maven-release.yml` publishes whenever the value differs from the merge commit's
first parent and no tag exists. Maven Central releases cannot be withdrawn.

- Never change `release.current-version` or `release.next-version` in an ordinary PR.
- Never dispatch the Release workflow outside the runbook: `workflow_dispatch` publishes unconditionally.
- Releases go through the runbook `.claude/skills/release/SKILL.md`. The first release (`0.1.0`) is a deliberate
  dispatch from `main`, only once the modules contain code.
- Do not rewrite the `cuioss/cui-java-module-template` literal in `.github/workflows/release.yml`; it only excludes the
  template repository.
- `maven-build.enable-snapshot-deploy` is `true`: every push to `main` deploys the SNAPSHOT modules to the Sonatype
  snapshot repository. That is not a release.
- There is no Maven site and no GitHub Pages (`pages.deploy-at-release: false`); do not add either back without the
  owner's decision.
- Ask the owner before touching `.github/project.yml`.
- Any PR that touches `.github/project.yml` starts the Release workflow on merge. The guard must skip it: check the run
  afterwards.

## Temporary Files

Use `.plan/temp/` for all temporary and generated files.
