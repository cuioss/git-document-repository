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
package de.cuioss.git.document.core;

import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Serial;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.ProtocolException;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.security.GeneralSecurityException;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;


import org.eclipse.jgit.lib.EmptyProgressMonitor;
import org.eclipse.jgit.lib.ProgressMonitor;
import org.eclipse.jgit.transport.Transport;
import org.eclipse.jgit.transport.TransportHttp;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.http.HttpConnection;
import org.eclipse.jgit.transport.http.HttpConnectionFactory;
import org.eclipse.jgit.transport.http.HttpConnectionFactory2;
import org.jspecify.annotations.Nullable;

/**
 * The one deadline of a whole transfer, from its start to its end, beside the timeout of each connect and read
 * (GDR-CORE-7). A server that keeps sending, one octet within every timeout per read, is never cut off by that
 * timeout; the deadline ends its transfer.
 * <p>
 * A transfer is ended in three places, checked against JGit 8.0.0:
 * <ul>
 * <li>Every connection of an HTTP transport is opened through the {@link HttpConnectionFactory} of {@link #bind},
 * which refuses, once the deadline has passed, to open a connection, to ask for the reply and to read or write a
 * further piece of it ({@link DeadlinePassedException}), and gives a connect and a read no longer timeout than the
 * time the deadline leaves.</li>
 * <li>A step that is under way is not ended by that: a write has no timeout, so a server that stops reading leaves
 * the writer blocked in the socket, and one call of the JDK for the reply reads until the status line and the header
 * lines are complete, which a server can send octet by octet. A thread of the deadline, alive for the length of the
 * transfer only, therefore closes the sockets of the transfer at the deadline, which ends the read or write under way
 * at once.</li>
 * <li>{@link #monitor()} answers {@code isCancelled} with {@code true} once the deadline has passed. JGit asks it
 * while it negotiates, receives and indexes a pack ({@code BasePackFetchConnection}, {@code PackParser},
 * {@code BasePackPushConnection}, {@code WalkFetchConnection}), also over a local transport, which opens no
 * connection.</li>
 * </ul>
 * {@link #ended()} then tells the caller that the deadline ended the transfer, whatever exception JGit made of it.
 * {@link #close()} stops the thread and, for a transfer a connection or JGit ended before the thread did, closes every
 * socket the transfer opened, so neither a thread nor a connection of an ended transfer is left. A transfer that ends before the deadline is not touched: its idle connections
 * stay with the JDK, which closes them after its keep-alive time.
 * <p>
 * The sockets are reached through the connections of {@code JDKHttpConnectionFactory}, the factory of JGit 8.0.0 unless
 * an application sets another one process-wide:
 * <ul>
 * <li>Its {@code JDKHttpConnection} keeps the {@link HttpURLConnection} to itself and opens it with
 * {@code URL.openConnection()}, so the factory of {@link #bind} hands it a URL with a stream handler that opens the
 * connection of the original URL and sees it first.</li>
 * <li>{@link HttpURLConnection#disconnect()} does not end a blocked write of an HTTPS connection: the JDK (25) closes a
 * TLS socket by sending an alert first, for which it waits for the lock the blocked writer holds
 * ({@code SSLSocketImpl.closeNotify}). So an {@link HttpsURLConnection} is given a socket factory of the transfer
 * ({@link TransferSockets}), which has the JDK open the TCP socket and layers the TLS socket of the wrapped factory
 * over it; closing the TCP socket needs no lock and ends the write at once. The wrapped factory is one on the trust
 * store of the JVM, never the default of the process. The host name is checked by the JDK alone
 * ({@link #verifying}).</li>
 * <li>The JDK reuses an idle connection only for the socket factory it was opened with, compared by identity
 * ({@code KeepAliveCache}), so a transfer reuses its own connections and never one whose socket it does not know.
 * The first request of a transfer therefore opens a connection of its own.</li>
 * <li>A connection through an HTTP proxy starts on a socket the JDK opens itself and no factory sees
 * ({@code NetworkClient.doConnect}), on which it sends {@code CONNECT} and reads the reply of the proxy; only then does
 * it ask the socket factory for the TLS socket over it. A proxy that never completes that reply is therefore ended by
 * {@link HttpURLConnection#disconnect()} of the connection, which the thread of the deadline calls for every
 * connection through a proxy whose tunnel is not made, again until the transfer is closed. Such a connection has a
 * socket factory of its own, which tells whether its tunnel is made, so the JDK reuses no other connection for it.
 * {@code disconnect} clears the client of the connection without its lock: a deadline that passes between two steps
 * of the exchange with the proxy can end the transfer with the {@link NullPointerException} of the JDK instead of
 * a result.</li>
 * </ul>
 * A connection of another factory is not known to the deadline, and neither is one whose URL is no URI: it is refused
 * its reads and writes after the deadline all the same, but a read or write of it that is under way is not ended.
 */
final class TransferDeadline implements AutoCloseable {

    private static final String PAST_DEADLINE = "the deadline of the transfer has passed";

    /** The content type of the reply a server of the smart protocol gives the first request of a fetch. */
    static final String UPLOAD_PACK_ADVERTISEMENT = "application/x-git-upload-pack-advertisement";

    /** The method of the one request a transfer of the smart protocol makes for the references of its remote. */
    private static final String GET = "GET";

    /** The pause between two closes of the connections of a transfer the deadline ended. */
    private static final Duration CLOSE_AGAIN = Duration.ofMillis(100);

    /** The name of the thread that closes the sockets of one transfer at its deadline. */
    static final String THREAD_NAME = "git-core-transfer-deadline";

    private final Duration length;

    /** The deadline in {@link System#nanoTime()}. */
    private final long end;

    private final AtomicBoolean ended = new AtomicBoolean();

    private final AtomicBoolean cancelled = new AtomicBoolean();

    /** The socket factory of the HTTPS connections of the transfer, set with the first one. */
    private final AtomicReference<@Nullable TransferSockets> sockets = new AtomicReference<>();

    /**
     * The connections of the transfer that go through an HTTP proxy. The JDK (25) opens the socket to such a proxy
     * itself ({@code NetworkClient.doConnect}: {@code new Socket(Proxy.NO_PROXY)}) and exchanges {@code CONNECT} on it
     * before it asks a socket factory for the TLS socket, so until then no factory of the transfer knows that socket.
     */
    private final List<Proxied> proxied = new CopyOnWriteArrayList<>();

    /** Whether the transfer is a push, whose first reply JGit judges itself. */
    private final AtomicBoolean push = new AtomicBoolean();

    private final Thread watch;

    private TransferDeadline(Duration length) {
        this.length = length;
        this.end = System.nanoTime() + length.toNanos();
        this.watch = Thread.ofPlatform().daemon().name(THREAD_NAME).unstarted(this::endAtTheDeadline);
    }

    /**
     * Starts the deadline of one transfer; the caller closes it when the transfer has ended.
     *
     * @param length the time the transfer has, positive
     * @return the deadline, running
     */
    static TransferDeadline start(Duration length) {
        var deadline = new TransferDeadline(length);
        deadline.watch.start();
        return deadline;
    }

    /** The time the transfer was given. */
    Duration length() {
        return length;
    }

    /**
     * Whether the deadline ended the transfer: a connection was refused or failed after it, the sockets were closed at
     * it, or JGit was told to cancel.
     */
    boolean ended() {
        return ended.get();
    }

    /**
     * Whether JGit was told to cancel. A transfer JGit returns from without an exception is complete unless it was:
     * JGit 8.0.0 {@code WalkFetchConnection.doFetch} leaves its loop on a cancel and returns.
     */
    boolean cancelled() {
        return cancelled.get();
    }

    private boolean passed() {
        return System.nanoTime() - end >= 0;
    }

    /**
     * Refuses a step of a connection once the deadline has passed.
     *
     * @throws DeadlinePassedException if the deadline has passed
     */
    private void check() throws DeadlinePassedException {
        if (passed()) {
            ended.set(true);
            throw new DeadlinePassedException();
        }
    }

    /** Records that a step of a connection failed after the deadline, as a read does whose timeout was shortened. */
    private void failed() {
        if (passed()) {
            ended.set(true);
        }
    }

    /**
     * The progress monitor of the transfer, which cancels it once the deadline has passed.
     *
     * @return the monitor
     */
    ProgressMonitor monitor() {
        return new EmptyProgressMonitor() {

            @Override
            public boolean isCancelled() {
                if (!passed()) {
                    return false;
                }
                ended.set(true);
                cancelled.set(true);
                return true;
            }
        };
    }

    /**
     * Declares the transfer a push, before its transport is bound. The reply to the first request of every other
     * transfer must be the advertisement of the smart protocol ({@code BoundConnection.getContentType}); that of a
     * push is left to JGit 8.0.0 {@code TransportHttp.openPush}, which refuses a server without the smart protocol
     * itself.
     */
    void push() {
        push.set(true);
    }

    /**
     * Binds an HTTP transport to the deadline: it opens its connections through the factory of the deadline around the
     * one it has. Any other transport opens no connection and is left as it is; {@link #monitor()} bounds it.
     *
     * @param transport the transport, before it connects
     */
    void bind(Transport transport) {
        if (transport instanceof TransportHttp http) {
            http.setHttpConnectionFactory(bound(http.getHttpConnectionFactory(), transport.getURI()));
        }
    }

    /**
     * The factory of the deadline around another one.
     *
     * @param factory the factory the connections come from
     * @param remote  the URL of the transport, which names the refusal of a server without the smart protocol
     * @return the factory that opens every connection as one of this transfer
     */
    HttpConnectionFactory bound(HttpConnectionFactory factory, URIish remote) {
        return new BoundConnectionFactory(factory, remote);
    }

    /**
     * Stops the thread of the deadline and waits for its end, and closes every socket of a transfer the deadline
     * ended. An interrupt of the calling thread while it waits is kept.
     */
    @Override
    public void close() {
        watch.interrupt();
        try {
            watch.join();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
        if (ended()) {
            closeConnections();
        }
    }

    /**
     * Waits for the deadline and then closes the sockets of the transfer, which ends every read and write on them.
     * It closes them again every {@link #CLOSE_AGAIN} until the transfer is closed: a connection whose connect to a
     * proxy was under way at the deadline has a socket to close only afterwards.
     */
    private void endAtTheDeadline() {
        try {
            Thread.sleep(Duration.ofNanos(Math.max(0, end - System.nanoTime())));
            ended.set(true);
            while (!Thread.currentThread().isInterrupted()) {
                closeConnections();
                Thread.sleep(CLOSE_AGAIN);
            }
        } catch (InterruptedException _) {
            // the transfer ended
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Closes the sockets of the transfer, and then every connection through a proxy whose tunnel is not made:
     * {@code disconnect} closes the socket to a proxy whose {@code CONNECT} reply is not complete, which ends the read
     * of that reply. A connection whose tunnel is made has its TLS socket over a socket closed just before and is
     * left to that: {@code disconnect} changes the state of a connection without its lock.
     */
    private void closeConnections() {
        @Nullable TransferSockets opened = sockets.get();
        if (opened != null) {
            opened.close();
        }
        for (Proxied connection : proxied) {
            connection.own().close();
            if (!connection.own().layered()) {
                connection.connection().disconnect();
            }
        }
    }

    /**
     * A connection through an HTTP proxy with the socket factory it alone has, which tells whether its tunnel is made:
     * the JDK asks the factory for the TLS socket over the tunnel.
     */
    private record Proxied(HttpsURLConnection connection, TransferSockets own) {
    }

    /**
     * The socket factory of the HTTPS connections of one transfer: every TLS socket is created by the factory it wraps,
     * and the TCP socket below it is kept, the one to close at the deadline.
     * <p>
     * The factory creates no unconnected socket: it keeps {@code SocketFactory.createSocket()}, which refuses with the
     * {@link SocketException} the JDK (25) {@code HttpsClient.createSocket} answers by opening a plain TCP
     * socket itself. {@code HttpsClient.afterConnect} then asks for the TLS socket layered over that one, here. A TLS
     * socket the wrapped factory connects itself, which {@code afterConnect} asks for only when the layering failed,
     * has no socket below it to keep.
     * <p>
     * Once the deadline ended the transfer the factory creates no socket: the JDK sends a request again on a new
     * connection when the first one failed ({@code HttpClient.parseHTTP}), which would otherwise outlive the sockets
     * closed at the deadline.
     */
    private final class TransferSockets extends SSLSocketFactory {

        private final SSLSocketFactory delegate;

        private final List<Socket> opened = new CopyOnWriteArrayList<>();

        TransferSockets(SSLSocketFactory delegate) {
            this.delegate = delegate;
        }

        /** Whether a TLS socket was asked for over a socket the JDK opened, as over the tunnel of a proxy. */
        boolean layered() {
            return !opened.isEmpty();
        }

        /** Closes every socket; a failure to close one leaves nothing to do. */
        void close() {
            for (Socket socket : opened) {
                try {
                    socket.close();
                } catch (IOException _) {
                    // closed as far as it can be
                }
            }
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return delegate.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return delegate.getSupportedCipherSuites();
        }

        /** Refuses a socket for a transfer the deadline ended. */
        private void refuseWhenEnded() throws SocketException {
            if (ended()) {
                throw new SocketException(PAST_DEADLINE);
            }
        }

        @Override
        public Socket createSocket(Socket below, String host, int port, boolean autoClose) throws IOException {
            opened.add(below);
            if (ended()) {
                // added first, so that a deadline that passes in between finds the socket or is found here
                below.close();
                throw new SocketException(PAST_DEADLINE);
            }
            return delegate.createSocket(below, host, port, autoClose);
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            refuseWhenEnded();
            return delegate.createSocket(host, port);
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            refuseWhenEnded();
            return delegate.createSocket(host, port, localHost, localPort);
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            refuseWhenEnded();
            return delegate.createSocket(host, port);
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
                throws IOException {
            refuseWhenEnded();
            return delegate.createSocket(address, port, localAddress, localPort);
        }
    }

    /** The refusal of a step of a connection after the deadline. */
    static final class DeadlinePassedException extends IOException {

        @Serial
        private static final long serialVersionUID = 1L;

        DeadlinePassedException() {
            super(PAST_DEADLINE);
        }
    }

    /**
     * The socket factory of the transfer, created with its first HTTPS connection; JGit opens the connections of a
     * transfer one after the other.
     */
    private TransferSockets transferSockets() throws SSLException {
        @Nullable TransferSockets known = sockets.get();
        if (known == null) {
            known = new TransferSockets(trustStoreSockets());
            sockets.set(known);
        }
        return known;
    }

    /**
     * The TLS sockets of the trust store of the JVM. A context without trust managers of its own takes those of the
     * installed providers ({@link SSLContext#init}), which read that trust store. It is neither the default context of
     * the process ({@link SSLContext#getDefault()}) nor the default socket factory of {@link HttpsURLConnection}, which
     * an application can replace by one that accepts every certificate.
     */
    private static SSLSocketFactory trustStoreSockets() throws SSLException {
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, null, null);
            return context.getSocketFactory();
        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            throw new SSLException("no TLS context on the trust store of the JVM", e);
        }
    }

    /**
     * Makes a connection verify its server whatever the defaults of the process are. It checks the certificate through
     * the given sockets, and the host name by the check of the JDK alone. The JDK (25) asks the verifier only for a
     * name its own check refused ({@code HttpsClient.checkURLSpoofing}), so a verifier that admits none leaves that
     * refusal.
     */
    private static void verifying(HttpsURLConnection connection, TransferSockets sockets) {
        connection.setSSLSocketFactory(sockets);
        connection.setHostnameVerifier((_, _) -> false);
    }

    /** Opens every connection as one of the deadline; the connections themselves come from the factory it wraps. */
    private final class BoundConnectionFactory implements HttpConnectionFactory2 {

        private final HttpConnectionFactory delegate;

        private final URIish remote;

        BoundConnectionFactory(HttpConnectionFactory delegate, URIish remote) {
            this.delegate = delegate;
            this.remote = remote;
        }

        @Override
        public HttpConnection create(URL url) throws IOException {
            check();
            return new BoundConnection(delegate.create(seeing(url)), remote);
        }

        @Override
        public HttpConnection create(URL url, Proxy proxy) throws IOException {
            check();
            return new BoundConnection(delegate.create(seeing(url), proxy), remote);
        }

        /** Lets the transfer see a connection of the JDK before it is used: an HTTPS one opens its sockets through it. */
        private URLConnection seen(URLConnection connection) throws IOException {
            if (connection instanceof HttpsURLConnection https) {
                verifying(https, transferSockets());
            }
            return connection;
        }

        /**
         * The URL a factory is handed in place of the original: equal in every part, with a stream handler that opens the
         * connection of the original and lets the transfer see it.
         */
        private URL seeing(URL url) {
            try {
                return URL.of(url.toURI(), new URLStreamHandler() {

                    @Override
                    protected URLConnection openConnection(URL ignored) throws IOException {
                        return seen(url.openConnection());
                    }

                    @Override
                    protected URLConnection openConnection(URL ignored, Proxy proxy) throws IOException {
                        URLConnection connection = url.openConnection(proxy);
                        if (proxy.type() == Proxy.Type.HTTP && connection instanceof HttpsURLConnection https) {
                            // a factory of its own: the JDK reuses no connection of another factory for it
                            var own = new TransferSockets(transferSockets().delegate);
                            verifying(https, own);
                            proxied.add(new Proxied(https, own));
                            return connection;
                        }
                        return seen(connection);
                    }
                });
            } catch (URISyntaxException | MalformedURLException | IllegalArgumentException _) {
                // a URL that is no URI is opened as it is, its connection unknown to the deadline
                return url;
            }
        }

        @Override
        public GitSession newSession() {
            return new BoundSession(delegate instanceof HttpConnectionFactory2 sessions ? sessions.newSession() : null);
        }
    }

    /**
     * The session of the wrapped factory, given the connection that factory created: JGit 8.0.0
     * {@code JDKHttpConnectionFactory} accepts no other type than its own.
     */
    private final class BoundSession implements HttpConnectionFactory2.GitSession {

        private final HttpConnectionFactory2.@Nullable GitSession session;

        BoundSession(HttpConnectionFactory2.@Nullable GitSession session) {
            this.session = session;
        }

        @Override
        public HttpConnection configure(HttpConnection connection, boolean sslVerify)
                throws IOException, GeneralSecurityException {
            if (session == null) {
                return connection;
            }
            if (!(connection instanceof BoundConnection bound)) {
                return session.configure(connection, sslVerify);
            }
            HttpConnection configured = session.configure(bound.delegate, sslVerify);
            return configured == bound.delegate ? bound : new BoundConnection(configured, bound.remote);
        }

        @Override
        public void close() {
            if (session != null) {
                session.close();
            }
        }
    }

    /**
     * A connection of the transfer: every step that waits for the server is refused after the deadline, and its
     * timeouts are no longer than the time the deadline leaves.
     * <p>
     * It is also where a server without the smart protocol is refused ({@link #getContentType()}): the transfer of
     * such a server is a walk the deadline cannot end without leaving references on objects the repository lacks.
     */
    private final class BoundConnection implements HttpConnection {

        private final HttpConnection delegate;

        private final URIish remote;

        BoundConnection(HttpConnection delegate, URIish remote) {
            this.delegate = delegate;
            this.remote = remote;
        }

        /** The time left in milliseconds, at least one: a timeout of zero is an infinite one. */
        private int remainingMillis() {
            return (int) Math.clamp((end - System.nanoTime()) / 1_000_000, 1L, Integer.MAX_VALUE);
        }

        /** Refuses the reply after the deadline. */
        private void reply() throws DeadlinePassedException {
            check();
        }

        @Override
        public int getResponseCode() throws IOException {
            reply();
            int code;
            try {
                code = delegate.getResponseCode();
            } catch (IOException e) {
                failed();
                throw e;
            }
            // the JDK answers with the status line it had read when its connection was closed at the deadline
            check();
            return code;
        }

        @Override
        public URL getURL() {
            return delegate.getURL();
        }

        @Override
        public String getResponseMessage() throws IOException {
            reply();
            return delegate.getResponseMessage();
        }

        @Override
        public Map<String, List<String>> getHeaderFields() {
            return delegate.getHeaderFields();
        }

        @Override
        public void setRequestProperty(String key, String value) {
            delegate.setRequestProperty(key, value);
        }

        @Override
        public void setRequestMethod(String method) throws ProtocolException {
            delegate.setRequestMethod(method);
        }

        @Override
        public void setUseCaches(boolean usecaches) {
            delegate.setUseCaches(usecaches);
        }

        @Override
        public void setConnectTimeout(int timeout) {
            delegate.setConnectTimeout(bounded(timeout));
        }

        @Override
        public void setReadTimeout(int timeout) {
            delegate.setReadTimeout(bounded(timeout));
        }

        /** A timeout in milliseconds no longer than the time the deadline leaves; zero is an infinite one. */
        private int bounded(int timeout) {
            int remaining = remainingMillis();
            return timeout <= 0 ? remaining : Math.min(timeout, remaining);
        }

        /**
         * The content type of the reply, refused for the reply to a {@code GET} of a transfer that is no push unless
         * it is the advertisement of the smart protocol.
         * <p>
         * JGit 8.0.0 {@code TransportHttp.getConnection} reads the type of the reply to {@code GET info/refs} once
         * ({@code isSmartHttp}) and, for any other type than {@value #UPLOAD_PACK_ADVERTISEMENT}, falls back to
         * {@code WalkFetchConnection}, which asks the server for one object after the other.
         * {@code WalkFetchConnection.doFetch} leaves its loop on a cancellation without an exception, and
         * {@code FetchProcess} then writes the references, so a walk the deadline ends leaves a branch on objects the
         * repository does not have, and the next fetch skips a reference that has not moved. The same comparison is
         * made here first: no object is asked for. A fetch of the smart protocol makes that one {@code GET} and
         * reads no other type than of the replies to its {@code POST} requests, so the rule goes by the method and
         * the transfer and not by the URL, which a redirect of the server changes. The reply to the first request of
         * a push is left to JGit, whose {@code openPush} refuses a server without the smart protocol itself
         * ({@code NotSupportedException}).
         *
         * @throws JGitRepositoryOperations.RemoteRefusedException if the reply to a {@code GET} of a transfer that
         *                                                         is no push is not the advertisement of the smart
         *                                                         protocol
         */
        @Override
        public String getContentType() {
            String type = delegate.getContentType();
            if (!push.get() && GET.equals(delegate.getRequestMethod()) && !UPLOAD_PACK_ADVERTISEMENT.equals(type)) {
                throw JGitRepositoryOperations.RemoteRefusedException.notSmartHttp(remote);
            }
            return type;
        }

        @Override
        public InputStream getInputStream() throws IOException {
            reply();
            return new BoundInput(delegate.getInputStream());
        }

        @Override
        public String getHeaderField(String name) {
            return delegate.getHeaderField(name);
        }

        @Override
        public List<String> getHeaderFields(String name) {
            return delegate.getHeaderFields(name);
        }

        @Override
        public int getContentLength() {
            return delegate.getContentLength();
        }

        @Override
        public void setInstanceFollowRedirects(boolean followRedirects) {
            delegate.setInstanceFollowRedirects(followRedirects);
        }

        @Override
        public void setDoOutput(boolean dooutput) {
            delegate.setDoOutput(dooutput);
        }

        @Override
        public void setFixedLengthStreamingMode(int contentLength) {
            delegate.setFixedLengthStreamingMode(contentLength);
        }

        @Override
        public OutputStream getOutputStream() throws IOException {
            check();
            return new BoundOutput(delegate.getOutputStream());
        }

        @Override
        public void setChunkedStreamingMode(int chunklen) {
            delegate.setChunkedStreamingMode(chunklen);
        }

        @Override
        public String getRequestMethod() {
            return delegate.getRequestMethod();
        }

        @Override
        public boolean usingProxy() {
            return delegate.usingProxy();
        }

        @Override
        public void connect() throws IOException {
            check();
            delegate.connect();
        }

        @Override
        public void configure(KeyManager[] km, TrustManager[] tm, SecureRandom random)
                throws NoSuchAlgorithmException, KeyManagementException {
            delegate.configure(km, tm, random);
        }

        @Override
        public void setHostnameVerifier(HostnameVerifier hostnameverifier)
                throws NoSuchAlgorithmException, KeyManagementException {
            delegate.setHostnameVerifier(hostnameverifier);
        }
    }

    /** The reply of a connection: no further piece is read after the deadline. */
    private final class BoundInput extends FilterInputStream {

        BoundInput(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            check();
            try {
                return in.read();
            } catch (IOException e) {
                failed();
                throw e;
            }
        }

        @Override
        public int read(byte[] buffer, int offset, int count) throws IOException {
            check();
            try {
                return in.read(buffer, offset, count);
            } catch (IOException e) {
                failed();
                throw e;
            }
        }
    }

    /** The request of a connection: no further piece is written after the deadline. */
    private final class BoundOutput extends FilterOutputStream {

        BoundOutput(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int octet) throws IOException {
            check();
            try {
                out.write(octet);
            } catch (IOException e) {
                failed();
                throw e;
            }
        }

        @Override
        public void write(byte[] buffer, int offset, int count) throws IOException {
            check();
            try {
                out.write(buffer, offset, count);
            } catch (IOException e) {
                failed();
                throw e;
            }
        }
    }
}
