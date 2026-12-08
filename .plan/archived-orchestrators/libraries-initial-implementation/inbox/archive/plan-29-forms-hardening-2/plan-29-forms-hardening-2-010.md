envelope_version=1
sender_type=plan
sender_id=plan-29-forms-hardening-2
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T06:43:13Z

# Candidate lesson: invented verb `qgate query` on manage-findings

Source: script-failure cluster `plan-marshall:manage-findings:manage-findings` (work log, 2 script_failure lines at 2026-11-30T17:36:40Z and 17:39:51Z, phase-3-outline / outline feedback loop, exit_code=2, failure_kind=argparse_rejection).

Observed: `manage-findings qgate query` was called twice. Logged detail: `query` is not a registered verb for `qgate`; registered verbs are add, clear, list, resolve, resolve-by-rule, resolve-evidenced.

Correct form: `manage-findings qgate list`.

Possible rule: the verb-paraphrase signature recurred within the same phase after the first rejection; a rejected verb should be corrected from the registered-verb list in the error before the next call.
