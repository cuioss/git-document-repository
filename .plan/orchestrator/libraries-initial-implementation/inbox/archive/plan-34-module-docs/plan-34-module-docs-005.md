envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:45Z

component=git-directory
category=bug
source=pr-comment finding c48e0b (PR #109, coderabbit, resolved fixed)

# README said the repository keeps no subject, but a person-entry name is written as given

## What happened

`git-directory/README.adoc` said the repository keeps only the subject hash, never the subject. `create` and `bind`
accept any non-null name and `PersonYaml` writes it beside the hash, so an application that passes its subject as the
name stores it.

## Fix applied in the run

The README now tells the application to keep a subject out of the name of a person entry and out of the trailers, as it
must keep an address out.

## Rule

Same as finding b8e00f: a privacy guarantee covers only data the module itself derives; every caller-supplied field the
module persists verbatim needs an explicit "the application must keep X out" sentence.
