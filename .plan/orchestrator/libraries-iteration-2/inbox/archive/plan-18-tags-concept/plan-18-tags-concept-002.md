envelope_version=1
sender_type=plan
sender_id=plan-18-tags-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-10T12:48:39Z

component=documentation
category=bug

# Documentation claims about defaults, enforcement and lifecycle must be checked against the code that implements them

## What happened

PR #140 (plan-18-tags-concept) described behaviour that the source code does not do. The review bot checked the
claims against the code and found four cases:

- ADR-0012 and the directory-and-catalogs concept described a "default installation" with a separate `persons`
  repository. In the code, `directory.persons.repository` defaults to `directory.repository`
  (`DirectoryConfiguration`), so an installation has one repository unless the operator sets the key (two findings).
- ADR-0011 suggested that the store keeps drafts private. `StoreWriter.drafts(pseudonym)` returns the drafts of any
  valid pseudonym. Drafts are never pushed, and who may read them is up to the application's access control.
- ADR-0011 defined a checkpoint as if it always carried its proof. `Checkpoints.create` writes the checkpoint before
  the anchor provider is asked for a proof, so a checkpoint can be pending.

## Lesson

For each statement about a default, a guarantee or a state ("by default", "is private", "a checkpoint is a proof"),
find the code that implements it: the configuration default, the method that enforces it, the order of the writes.
Write down where the guarantee is enforced (store or application) and which intermediate states exist. If no code
implements the claim, change the sentence so it says what the code does, or name the setting or caller that makes
the claim true. A reviewer who works through the claims this way finds such errors, so the author should check them
first.
