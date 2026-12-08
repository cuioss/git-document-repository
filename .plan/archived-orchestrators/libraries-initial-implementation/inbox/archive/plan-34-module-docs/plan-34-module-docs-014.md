envelope_version=1
sender_type=plan
sender_id=plan-34-module-docs
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-06T15:42:58Z

component=git-core
category=improvement
source=pr-comment finding c2fec1 (PR #109, coderabbit, resolved fixed)

# Usage guide implied the REFLOG_NOT_WRITTEN warning names its cause

## What happened

After the fix for 8dff84, the guide suggested an operator could identify the configuration error from the warning.
`REFLOG_NOT_WRITTEN` (GIT_CORE-103) logs only the id of the created commit.

## Fix applied in the run

The guide says the warning carries only the commit id and lists the three causes the tests cover: invalid
`core.logAllRefUpdates`, a directory where the HEAD reflog belongs, an unchecked exception of the reflog step.

## Rule

When a guide points an operator at a log message, quote what the `LogRecord` actually carries (its parameters), read from
the module's log-message holder.
