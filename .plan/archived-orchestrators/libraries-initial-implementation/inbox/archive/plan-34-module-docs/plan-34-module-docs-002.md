envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:41Z

component=git-directory
category=bug
source=pr-comment finding b8e00f (PR #109, coderabbit, resolved fixed)

# README promised the module keeps no e-mail address, broader than the code enforces

## What happened

`git-directory/README.adoc` said the module keeps no e-mail address. The attestation trailers (`IdentityTrailers`) are
written verbatim after a syntax check only, and the person name is saved as given, so an application can still put an
address into a commit or an entry.

## Fix applied in the run

The README now says the module has no e-mail field and writes no address of its own; a commit carries an address only
when `commit.email` is true and the application passes one in the `Author`; name and trailers are not checked, so the
application must keep an address out of both.

## Rule

A privacy statement in a module guide states only what the code enforces. Before writing "the module keeps no X",
trace every input the module writes verbatim (names, trailers, free-text fields) and qualify the claim for each.
Related findings in the same run: c48e0b, 9c6b2f.
