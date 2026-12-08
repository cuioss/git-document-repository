envelope_version=1
sender_type=plan
sender_id=plan-26-git-timestamp-hardening
epic=libraries-initial-implementation
kind=candidate-lesson
created=2026-11-30T14:05:31Z

# Candidate lesson: building the SSLContext through cui-http dropped the JVM client key material

Source plan: plan-26-git-timestamp-hardening. Review-bot finding f3c235 (CodeRabbit, PR #88, `git-timestamp/.../SharedHttpClient.java:92`), resolution `fixed` by TASK-8 (commit 56988ba).

## Defect

The transport was moved from a JDK `HttpClient` (JVM default `SSLContext`) to one shared cui-http 3.2 `HttpHandler`. cui-http builds its own context with `SSLContext.init(null, trustManagers, ...)`. That context has an empty KeyManager, so the client key material from `javax.net.ssl.keyStore` was silently lost. An RFC 3161 authority that requires mutual TLS would fail the handshake, `obtain` would return `UNAVAILABLE`, and the subject would stay pending.

## Fix

The operator chose to pass the JVM default `SSLContext` to the shared handler. This keeps the JVM default trust, the host-name check and the connect timeout. A test asserts that the shared client carries that context.

## Second part of the same comment, kept as it is

`HttpHandler` always sets `SSLParameters.setProtocols([TLSv1.2, TLSv1.3])`, which overrides a narrower `-Djdk.tls.client.protocols`. This was kept: the documented policy is TLS 1.2 or 1.3, and a TLS 1.3-only floor would shut out TLS 1.2 authorities. A deployment that must forbid TLS 1.2 can still do so through `jdk.tls.disabledAlgorithms`.

## Candidate rule

When an HTTP transport moves onto a library-built `SSLContext` (cui-http `HttpHandler` or similar), check what the old default context supplied besides trust: client KeyManagers, protocol lists, and so on. Pass the JVM default context explicitly when those must survive. Pin each one with a test.
