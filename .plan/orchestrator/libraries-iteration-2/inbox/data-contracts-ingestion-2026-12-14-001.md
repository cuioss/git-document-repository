envelope_version=1
sender_type=orchestrator
sender_id=data-contracts-ingestion-2026-12-14
epic=libraries-iteration-2
kind=finding
created=2026-12-14T11:42:58Z

# Descriptors as contracts: one rule for kinds, schemas, workflows, catalogs and the store configuration (code and spec follow-ups)

Where it comes from:
- The article "Wie Data Contracts Governance in verteilten Datenprodukten automatisieren" (Ole Bause, heise Developer,
  2026-12-11). Its framework is cited here, not copied:
  - A *policy* says what must hold, a *standard* (a schema) says how it can be written, the *contract* (the file)
    declares the case, and only a *control* checks or enforces it.
  - A schema *allows* a field without *requiring* it, so requiring it is a policy check above the schema.
  - Each requirement goes through four stages: declare; validate the file, and the real data against it; enforce in the
    component that acts; monitor what only shows in operation.
  - A version diff flags an incompatible change, and a person decides whether it is admissible.
  - Consequences are graded in advance, and exceptions are time-boxed.
  - A check proves presence and form, not adequacy.
- A read-only analysis of this repository at `ea18209`, made in an ingestion session on 2026-12-14. It asked whether the
  libraries' configuration files and descriptors follow one common contract: precondition, responsibility, version,
  validation and consequence. Nothing in this repository was changed.
- A sibling message with the application side went to the inbox of `ui-extensibility` in `cuioss/Audit-Notary`.

## The finding in one paragraph

There is no common rule. Each loader is specified in its module's design. What the modules share is conventions only:
- results instead of exceptions (`MALFORMED` at start, `doc/requirements/general.adoc:165-168`);
- a detail that names a position, a key or a rule and never a value (GDR-NFR-3);
- bounded reads.

ADR-0009's "a configuration list states what must be present" comes closest to a policy layer, and it is about presence
only. No descriptor has a version, and breaking changes are allowed until 1.0 without migration (the owner's Q36). The
proposals below respect Q36: none of them promises a migration.

## Where the descriptors diverge today

- **Unknown keys:**
  - refused in `kinds.yaml` and workflows (`git-forms/doc/design.adoc:173`, `:846`; PLAN-15 deliverable 1 keeps `x-`
    keys and refuses the rest);
  - ignored in the store configuration "since modules above `git-store` share the tree"
    (`git-store/doc/design.adoc:1671-1672`);
  - ignored in person entries ("further keys are ignored", `git-directory/doc/design.adoc:239-241`), although GDR-DIR-2
    says "no other field unless the operator extends the schema" (`doc/requirements/git-directory.adoc:29-30`);
  - kept as annotations in schemas (`git-forms/doc/design.adoc:283-286`), where only `gdr-split` is checked
    (`:594-598`). *Inferred:* a mistyped `gdr-` keyword passes silently.
- **How much fails:** the allowed-signers file fails as a whole, a catalog fails alone, and a person entry is left out
  alone.
- **Dangling references:** a stage part that is not in the schema is refused. A `when` pointer that selects nothing
  "never holds and is no error" (`git-forms/doc/design.adoc:1353-1356`). A missing deadline field "gives no deadline"
  (`:1415-1417`).
- **Validation before commit:** catalogs get an opt-in save step (PLAN-06, open). Nothing validates a changed catalog
  committed outside the library (`doc/concepts/directory-and-catalogs.adoc:84-87`). Kinds, schemas, workflows and
  templates are checked only when an application loads them.
- **Validation as a whole:** nothing checks a content repository's configuration as a whole in CI. `VerifyOutput` reads
  neither `kinds.yaml` nor the registry (`git-forms/doc/design.adoc:769-771`). Nothing revalidates stored documents
  against the current schema.
- **Personal data:** no schema can mark personal data. The data-protection concept relies on pseudonyms in fields
  (`doc/concepts/data-protection.adoc:29-38`), and nothing enforces it beyond `format: gdr-person`.

## Proposals

### D1. A descriptor-contract requirement or ADR (new GDR-GEN-n; PLAN-15 deliverable 5's ADR, or a documents-only plan like PLAN-18)

- **Target:** one table, with one row per descriptor and configuration section:
  - `kinds.yaml`, schema, workflow, template, `.counter`;
  - the store tree, the registry, the allowed signers, the `directory.*` section;
  - catalogs and person entries.
- **What each row states:**
  - the unknown-key policy: refused, with `x-` as the one escape;
  - how much fails: file, catalog, or entry;
  - the result and detail shape;
  - who writes the descriptor;
  - the consequence class, decided in advance.
- **Divergences:** each is either kept with its reason (the shared store tree is a good one) or aligned. The person-entry
  rule and GDR-DIR-2 need one of the two changed.

### D2. Reserve the `gdr-` keyword prefix in schemas (PLAN-14 deliverable 1, with `gdr-title`)

- **Target:** an unknown keyword that starts with `gdr-` makes the schema `MALFORMED` at parse, the way `gdr-split`
  already is checked where it stands.
- **Built today:** workflows reserve `gdr-` only for transition ids (PLAN-15).

### D3. A `VerifyConfiguration` main (beside PLAN-14 deliverable 3's `ListDocuments`, or a new plan)

- **Target:** for a content repository, without an application:
  - load `kinds.yaml` with a registry stub, and every schema, workflow and template, through `Definition.of`;
  - read the `directory.catalogs` schemas and the catalog files;
  - cross-check workflow `when` and deadline pointers and restricted links against the schemas and the declared catalogs.
- **Output:** the exit codes of `VerifyOutput` (0, 1, 2) and GDR-NFR-3 details.
- **Why:** an application's administrator (Audit Notary's configuration repository) can run it in CI before a change is
  applied, which today happens only at load. The precedent is GDR-FORMS-4's "run from CI without the application".

### D4. Stored data against the current schema (PLAN-14 deliverable 3 as a `--validate` mode, or PLAN-20 deliverable 2 as an index flag)

- **Target:** run the schema validator over every stored document of a kind and report keys and pointers only.
- **Why:** this is the article's "validate the data against the contract", and the drift signal after a schema change.
  Today a stored document is found invalid only when someone saves it again (inferred from GDR-FORMS-2).

### D5. Record the configuration revision with a save (PLAN-15 deliverable 4's trailer, or PLAN-11 deliverable 3's reserved block)

- **Target:** each save records the commit of the configuration (or the schema's digest) it was validated against.
  - CI checks could then apply the rules that were in force. Today PLAN-16 deliverable 4's check "applies the current
    workflow from the commit given with `--since`" (PLAN-16, lines 40-42).
  - Audit Notary's open point on schema evolution (`doc/use-cases/09-categories.adoc:365-367` there) could show a
    released document against its own schema.

### D6. An advisory schema compatibility report (no staged plan fits; after PLAN-14 and PLAN-16)

- **Target:** compare two revisions of a kind and list the breaking changes:
  - a `required` field added;
  - a property removed;
  - an enum narrowed;
  - a state removed that stored documents are in.
- **Who decides:** a person. Per Q36 nothing is migrated. The report makes the decision an informed one.

### D7. A personal-data classification keyword (no staged plan fits; the data-protection concept)

- **Target:** a schema keyword, for example `"gdr-personal": true`, and a store option for how a schema without marks is
  treated.
- **What marked fields do:**
  - they are kept out of `ListDocuments` output, index details and logs;
  - they are listed for an erasure request.
- **Optionally:** a field that holds a person must be `gdr-person`.
- **Limit:** the mark supports a control, it does not prove lawful processing.
- **Built today:** PLAN-14 handles names ad hoc with `--names`.

### D8. Declared consequences for rules that are silent today (PLAN-16 deliverable 5)

- **Target:** a `when` or deadline field that names no property of the schema is either refused at load or logged once
  per load as a warning, decided in advance and documented in the workflow design.
- **Built today:** PLAN-16 deliverable 5 already adds the first schema cross-check, the offset field type, so extending
  it there is natural.

### D9. The catalog check outside the store (a follow-up to PLAN-06; PLAN-07 relies on it)

- **Target:** expose PLAN-06's `Catalogs.saveStep` check as a CI main, so that catalog commits made outside the library
  are checked too.

### D10. For Audit Notary's PLAN-03 (an answer requested)

Audit Notary's decision (a) puts a content element's display descriptor into "the document type's entry in
`kinds.yaml`", but `kinds.yaml` refuses unknown keys. Will `x-` keys be kept in `kinds.yaml` as PLAN-15 keeps them in
workflows, or should the descriptor live in the application's own `category.yaml`? Either answer unblocks Audit Notary's
PLAN-03 deliverable 3.

## Recommended actions

1. Write D1 as documents: an ADR or a requirement in `doc/requirements/general.adoc`, in PLAN-15 deliverable 5 or a
   documents-only plan. The divergences above are its checklist.
2. Take D2 into PLAN-14 deliverable 1. Take D3 and D4 into PLAN-14 deliverable 3, or split them into a new inspection
   plan if PLAN-14 would exceed its deliverable cap.
3. Take D5 into PLAN-15 deliverable 4 (trailer) or PLAN-11 deliverable 3 (reserved block), and D8 into PLAN-16
   deliverable 5.
4. D6 and D7 fit no staged plan. Stage them after PLAN-14 and PLAN-16, or record them in the owner register with the
   reason they wait. D7 is a data-protection decision of the owner.
5. D9 waits for PLAN-06 to land.
6. Answer D10 to `ui-extensibility`'s inbox.
