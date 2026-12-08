envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:06:02Z

# Candidate lesson: an unchecked JDK exception from getSubjectAlternativeNames escaped verify, and the cui-rewrite marker for the catch is only honoured before `catch`

Source plan: plan-26-git-timestamp-hardening. Review-bot finding f64657 (CodeRabbit, PR #88, `TimeStampTokens.java:502`), resolution `fixed` by TASK-8. The follow-on rewrite problem was fixed by TASK-9 (commit 4ce9546; Sonar java:S2147 and java:S1135).

## Defect 1 (review finding)

`namesSigner` caught only `CertificateParsingException` around `X509Certificate.getSubjectAlternativeNames()`. For a 32-octet IPv6 `iPAddress` whose mask is not contiguous, the JDK throws an unchecked `RuntimeException` ("IPAddress cannot be parsed"; observed in OpenJDK 25.0.3, `X509CertImpl.makeAltNames`). The certificate parser accepts such an entry. So an untrusted signer certificate could make `verify` throw instead of returning a rejection. Fix: an alternative name that cannot be rendered is treated as a name mismatch (`TSA_NAME_MISMATCH`). The test first reproduces the JDK behaviour with such a certificate.

## Defect 2 (tooling, found while fixing defect 1)

The project's pre-commit gate (`verify -Ppre-commit`) runs the cui-open-rewrite recipe `de.cuioss.rewrite.logging.InvalidExceptionUsageRecipe` (cui-open-rewrite 1.4.1). It flags every catch of `Exception`, `RuntimeException` or `Throwable`, multi-catch included. If not suppressed, it inserts `/*TODO: Catch specific not RuntimeException...*/`, which Sonar then reports as S1135. TASK-9 read the recipe and `RecipeSuppressionUtil` with javap. They honour `// cui-rewrite:disable InvalidExceptionUsageRecipe` only in the prefix of the `catch` itself (between the try block's closing brace and `catch`), in the prefix of the enclosing `try`, in the prefix of the enclosing method declaration, or at the end of the try block. A marker inside the catch body (`catch (RuntimeException e) { // cui-rewrite:disable ...`) is not read, and the TODO is re-inserted.

## Working form (as in git-store `SourceSigner.java`)

```java
try {
    alternatives = certificate.getSubjectAlternativeNames();
}
// reason: the provider throws an unchecked exception for an unrenderable name
// cui-rewrite:disable InvalidExceptionUsageRecipe
catch (CertificateParsingException | RuntimeException e) {
    return false;
}
```

## Candidate rules

1. Around JDK certificate accessors on untrusted input, expect unchecked exceptions as well as the declared checked ones, and map them to the documented rejection.
2. To catch `RuntimeException` deliberately in this repository, put `// cui-rewrite:disable InvalidExceptionUsageRecipe` on its own line directly before `catch` (or above the method), never inside the catch body. After `verify -Ppre-commit`, check that the file has no inserted TODO.
