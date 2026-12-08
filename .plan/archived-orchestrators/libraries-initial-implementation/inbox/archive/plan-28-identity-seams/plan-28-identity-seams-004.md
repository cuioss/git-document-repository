envelope_version=1
sender_type=plan
sender_id=plan-28-identity-seams
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T11:20:26Z

## Candidate: a public evidence factory undermines "only the store writes the evidence"

**Signal:** Q-Gate finding 9d7e4c (3-outline, warning, resolved taken_into_account), component deliverable-2, file `git-store/src/main/java/de/cuioss/git/document/store/Attestation.java`.

**What happened:** The outline made `Attestation.verified(Attestation)` a public static factory, because git-forms (a separate JPMS module) has to reach it. Any caller of `StoreWriter.save/release` can therefore obtain the mark and get `Identity-Verification: performed` written without any `IdentityVerifier` having run. The outline's risk mitigation still said that only the store's own mark writes the evidence trailer, which no longer held. The resolution kept the factory public and stated the real trust boundary (the trailer records that the caller claims a verification ran) in the Javadoc, GDR-STORE-13 and ADR-0009, and added `verified` to the frozen names.

**Possible rule:** when a cross-module API is made public so a sibling module can reach it, re-check every claim that the capability is restricted. In JPMS, either restrict it (qualified export, or a handle only the intended module can obtain) or state the trust boundary honestly; do not keep a mitigation that assumes the factory is private.

**Classification:** left to the orchestrator (project design lesson for git-store/git-forms; caught before execution by the Q-Gate).
