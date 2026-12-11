envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:43Z

component=doc-requirements
category=bug
source=pr-comment a4e598 (coderabbit, PR 148, doc/requirements/git-messaging-inbox.adoc:16, fixed)

# A placement rule must hold in the default configuration, not only the recommended one

## What happened

The inbox lives with the person entries. When `directory.persons.repository` is unset it resolves to the content
repository, so the inbox would lie in `content`, contradicting the concept's "message files are never in content".
Fixed: GDR-INBOX-1 and the concept state where the inbox lies in the single-repository setup and that its history
keeps removed and erased messages there.

## Rule

When a design says data "never" lies in some store, check every configuration default and fallback that can resolve
to that store.
