# Landing analysis: PLAN-26, tags on catalog entries and the own tag write

- Pull request: #211, merged through the merge queue as `c1d32a9e` on 2026-12-23 (head `18613566`, 32 files, one PR).
- Run: `/land-spec`, Fable 5.2, `effort=high`. Landing message `rb-26-tags-on-catalog-entries-001` (landing-check:
  complete except `total_tokens`).
- Re-read at 11:05 UTC: `merge_allowed: true`, 0 unresolved threads; CI `verify` on Java 25 and 27 and `sonar-build` pass.
  The gate counts 0 review-body findings against the run's 6 (known parser gap). Sonar's open count is **not
  re-verified**: `read_open_issues` answers `undecidable` (`head_revision_unavailable`), the run reports 0.
- CodeRabbit reviewed `296157a5`; no reviewer saw `762e5b41` (two fixes) or `18613566` (indentation). The analysis below
  read both.
- Two owner questions asked by the run: the shape of `saveTags`, the NOTE lines of GDR-DIR-11 and -14.
- Plan profile: `consolidating`.

## Fidelity

`D/` = `git-directory/src/main/java/.../directory/`, `T/` its tests; lines at `c1d32a9e`.

| # | Deliverable | Met | Evidence |
|---|---|---|---|
| 1 | Tags on catalog entries (GDR-DIR-15) | yes | `D/CatalogSnapshot.java:184,861,1347`, `D/EntryTags.java:67,113`, `D/Catalogs.java:557-564`; `T/CatalogEntryTagsTest.java:205,303,358,415`, `T/CatalogCheckTest.java:470-568` |
| 2 | Own tag write `saveTags` (GDR-DIR-12) | yes, with L1-1 | `D/GitPersonDirectory.java:2612,2665`; `T/SaveTagsTest.java:229,315,344,558` |
| 3 | Documentation | yes | `git-directory/doc/design.adoc:1087,1285`, `usage.adoc:679`, `doc/requirements/git-directory.adoc:195,278` |
| 4 | Corrections of PLAN-19 (a) to (e) | yes | `D/SearchText.java:72`, `D/GitPersonDirectory.java:1674-1676,2378,2454`; `T/SearchTextTest.java:103`, `T/PersonSearchTest.java:428,629`, `T/SaveTagsTest.java:558,612` |

## Three-layer analysis

One read-only leaf (level 3; one landing, one leaf). By reading: no build, no test run. The orchestrator re-read every
finding at its line. Verdict: layer 1 one info; layer 2 one minor; layer 3 three infos, no functional defect.

- L1-1 info: "no other field changes" (deliverable 2, Done when) does not hold for a hand-written bound entry without
  initials: `saveTags` assigns them, as GDR-DIR-18 asks of its next attested write (`doc/requirements/git-directory.adoc:339`).
  The code follows the requirement; the spec was too narrow. The run decided it itself (D8) and documents it.
- L2-1 minor: no test covers that assignment; `boundEntry` always has initials (`T/SaveTagsTest.java:130-134`) and no other
  test calls `saveTags`.
- L3-1 info: `design.adoc:1094` says "with one exception", `usage.adoc:655` and the Javadoc
  (`D/GitPersonDirectory.java:2584`) "unless"; the initials case is a second one, stated a few sentences later in each.
  ADR-0013 (:108) says "changes only the tags" without it.
- L3-2 info: the log rule `ENTRY_DELETED` (`D/CatalogCheck.java:81`) says "an entry the tip serves" and is also logged for
  an entry of a held-back catalog, which the tip does not serve. The refusal is right.
- L3-3 info: a Javadoc line of 190 characters, `D/GitPersonDirectory.java:93`.
- Documented limit, no defect: a save that repairs a catalog unreadable for another reason than an unknown tag may drop
  an entry of it (`design.adoc:277-279`).

Checked and fine: the two-step tag check, unreadable tag catalogs, the check on the tip of every attempt, the exact list of
all three tag writes, unpaired surrogates, `withSubTeams()` without a membership. No test that cannot fail was found.

## Conformance

No broad catch or throw, no git read outside `RepositoryReader`, no value in a detail or log line, no test reads a document,
no `pom.xml` or `.github` change. No deviation.

## Run report leads

Confirmed: H1, H2, the NOTE lines, the behaviour change, both reviewer fixes, D1, D3 to D8, no document names PLAN-26.
"Nothing of the spec is left open" holds but for L1-1. Not checked: tests seen failing before the fix, coverage, build times.

**For consumers:** `tags` of an application catalog is a typed key now, no longer in `fields()` or shown to the schema; a
catalog with a field `tags` of its own meaning must rename it. `CatalogEntry` and `CatalogQuery` have one more component.

## Routing (consolidating)

- No deliverable: no blocker, major, false claim or test that cannot fail. L1-1, L2-1, L3-1 to L3-3 stay here.
- Closed by this landing: the `git-directory` items of PLAN-19 (L3-1, L3-2, L3-3, L3-5, L2-1). L2-2 stays with PLAN-28.
- PLAN-20 and PLAN-24 read `git-directory` again at `main` before their emit.
- Run residue for `/land-spec`: the gate re-indents a continuation line inside a nested call (two extra commits); a module
  test run needs `-am` and an explicit `--timeout`; `verify` hit its learned 1000 s bound on a loaded machine.

## Metrics

Tokens unknown. 32 files, +2848 / −322.
