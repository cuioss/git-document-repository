envelope_version=1
sender_type=plan
sender_id=plan-15-directory-catalogs-persons
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-12-01T12:39:25Z

## Candidate lesson: the code-review loop-back ceiling is spent early, while later rounds still find documentation defects

**Observation.** In plan-15-directory-catalogs-persons the code-review step recorded `outcome=loop_back` three times (08:00Z, 08:21Z and 10:43Z), which is the loop-back ceiling of 3 for that step. The review kept running full rounds after that (a closing round at 11:58Z left ten advisories open at 14df6a0). The dispatcher reports that rounds up to round 5 still found documentation defects, among them false statements, and that these could then only be fixed as inline corrections outside the loop-back budget, with no fresh review round to verify them. Of this, the three loop_back records are verified in the decision log; the count of rounds and the false-statement characterisation are the dispatcher's report and were not re-derived here.

**Why it matters.** A false statement in documentation or in a Javadoc is a correctness defect for the reader, and the first review rounds concentrate on code. The budget is spent on code findings before documentation is read closely, so the late, cheaper-to-miss defects land after the budget is gone.

**Corrective action (for the orchestrator to weigh).** Either review documentation and Javadoc claims in the first full round (a dedicated pass that checks each statement against the code it describes), or let a loop-back that fixes only documentation draw from a separate, smaller budget. As long as neither exists, treat an inline correction after budget exhaustion as unreviewed and run the verifier over it.

**Evidence.** Decision log of plan-15-directory-catalogs-persons: record-step entries 579363, a44b73 and 095a0b (code-review loop_back, three of them), b815b6 (ten advisories left open at 14df6a0).
