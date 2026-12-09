/*
 * Copyright © 2026-present CUI-OpenSource-Software (info@cuioss.de)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.cuioss.git.document.timestamp;

import java.net.URI;
import java.net.http.HttpClient;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.SSLContext;

import de.cuioss.http.client.handler.HttpHandler;
import org.jspecify.annotations.Nullable;

/**
 * The one HTTPS client every configured {@link Rfc3161AnchorProvider} of the JVM shares: a lazily built,
 * process-wide {@link HttpHandler} of cui-http 3.2, whose {@link HttpHandler#createHttpClient()} returns the
 * handler's single JDK {@link HttpClient}.
 * <p>
 * The handler is built for HTTPS only ({@code allowInsecureHttp} left at its default {@code false}), with
 * {@code verifyHostname(true)}, with {@code connectionTimeoutSeconds(}{@value #CONNECT_TIMEOUT_SECONDS}{@code )} and
 * with the JVM default context {@link SSLContext#getDefault()} as {@code sslContext}: it holds the JVM default trust and
 * the client key material the JVM is configured with ({@code javax.net.ssl.keyStore}), so an authority that requires a
 * client certificate stays reachable, as it was over the JDK default {@link HttpClient}. A context left to cui-http 3.2
 * would hold no key material: its {@code SecureSSLContextProvider} initialises its own context with no key managers.
 * cui-http 3.2 hands a context the caller supplies to the client unchanged ({@code SecureSSLContextProvider
 * .getOrCreateSecureSSLContext} returns it, {@code HttpClient.Builder.sslContext} receives it; checked with
 * {@code javap} on cui-http 3.2) and pins the protocols TLS 1.2 and TLS 1.3 through the SSL parameters of the client,
 * which {@code jdk.tls.disabledAlgorithms} can narrow further. Its client follows no redirect:
 * cui-http 3.2 builds it with {@code HttpClient.newBuilder()}, the connect timeout, the context and parameters naming
 * the protocols only, and never sets {@code followRedirects}, whose default is {@link HttpClient.Redirect#NEVER}; the
 * redirect policy of the handler applies only to its own {@code send}, which the transport does not use. The JDK
 * client sets the endpoint identification algorithm {@code HTTPS} on every connection itself
 * ({@code AbstractAsyncSSLConnection} of {@code java.net.http}, OpenJDK 25), so the parameters of the handler do not
 * turn off the check of the host name.
 * <p>
 * The builder of cui-http 3.2 requires a URI, which the shared client never uses: each request names its own. The
 * handler is built with the {@code timestamp.url} of the first request a configured provider sends. Two first calls
 * racing publish exactly one handler through a single compare-and-set; the loser closes the handler it built. The
 * shared handler lives for the JVM and is never closed.
 * <p>
 * A first build that fails publishes nothing: the exception reaches the caller, the holder stays empty, and the next
 * call tries again. {@link SSLContext#getDefault()} reports a default context that cannot be initialised, a key store
 * or trust store that cannot be read included, as {@link NoSuchAlgorithmException}: the constructor of
 * {@code SSLContextImpl.DefaultSSLContext} throws the {@code KeyManagementException} its holder kept, and
 * {@code Provider.Service.newInstance} wraps it in a {@link NoSuchAlgorithmException} that {@code GetInstance} and
 * {@code SSLContext.getInstance("Default")} pass on (checked against the sources of OpenJDK 21, {@code jdk21u}). This
 * holder wraps it in an {@link IllegalStateException}. The JDK keeps that failure for the life of the JVM, so a retry
 * of the JVM-wide holder fails the same way; a holder with another context source can succeed.
 * <p>
 * The JVM-wide holder is one instance of this class; the tests create holders of their own, with the JVM default
 * context or a context source of their own, to race first calls without touching the JVM-wide one.
 */
final class SharedHttpClient {

    /** The time to establish a connection, in seconds. */
    static final int CONNECT_TIMEOUT_SECONDS = 10;

    /** The source of the TLS context of a holder's client. */
    @FunctionalInterface
    interface ContextSource {

        /**
         * Returns the context.
         *
         * @return the context
         * @throws NoSuchAlgorithmException if the context is not available
         */
        SSLContext context() throws NoSuchAlgorithmException;
    }

    private static final SharedHttpClient JVM = new SharedHttpClient();

    private final AtomicReference<@Nullable HttpHandler> shared = new AtomicReference<>();
    private final ContextSource contexts;

    /** Creates an empty holder on the JVM default context; production code uses the JVM-wide holder. */
    SharedHttpClient() {
        this(SSLContext::getDefault);
    }

    /**
     * Creates an empty holder on a given context source, for the tests to stand in for the JVM default context.
     *
     * @param contexts the source of the context
     */
    SharedHttpClient(ContextSource contexts) {
        this.contexts = Objects.requireNonNull(contexts, "contexts");
    }

    /**
     * Returns the JVM-wide holder.
     *
     * @return the holder every configured provider shares
     */
    static SharedHttpClient jvm() {
        return JVM;
    }

    /**
     * Returns the client the JVM shares, building its handler on the first call.
     *
     * @param url an {@code https} URL the builder of the handler requires; only the first call's URL is used, and
     *            the client never sends to it on its own
     * @return the shared client
     * @throws IllegalStateException    if the JVM default context is not available
     * @throws IllegalArgumentException if the first call names a URL that is not {@code https}
     */
    static HttpClient client(URI url) {
        return JVM.get(url);
    }

    /**
     * Returns the client of this holder, building its handler on the first call. A build that fails publishes
     * nothing, so the next call builds again.
     *
     * @param url an {@code https} URL the builder of the handler requires; only the first call's URL is used
     * @return the client of this holder
     * @throws IllegalStateException    if the context source reports the context as not available
     * @throws IllegalArgumentException if the builder of the handler refuses, as for a URL that is not {@code https}
     */
    HttpClient get(URI url) {
        Objects.requireNonNull(url, "url");
        HttpHandler handler = shared.get();
        if (handler == null) {
            HttpHandler built = HttpHandler.builder()
                    .uri(url)
                    .sslContext(context())
                    .verifyHostname(true)
                    .connectionTimeoutSeconds(CONNECT_TIMEOUT_SECONDS)
                    .build();
            if (shared.compareAndSet(null, built)) {
                handler = built;
            } else {
                // another first call won the race: its handler is the shared one
                built.close();
                handler = Objects.requireNonNull(shared.get(), "shared handler");
            }
        }
        return handler.createHttpClient();
    }

    /**
     * Returns the context of this holder, for the JVM-wide holder the JVM default context with the JVM default trust
     * and key material.
     *
     * @return the context of the source
     * @throws IllegalStateException if the source reports the context as not available
     */
    private SSLContext context() {
        try {
            return contexts.context();
        } catch (NoSuchAlgorithmException e) {
            // SSLContext.getDefault reports a default context that cannot be initialised, an unreadable key store
            // included, this way (OpenJDK 21); without a context no HTTPS is possible
            throw new IllegalStateException("the default SSL context is not available", e);
        }
    }
}
