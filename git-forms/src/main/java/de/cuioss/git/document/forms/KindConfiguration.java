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
package de.cuioss.git.document.forms;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.Snapshot;
import de.cuioss.git.document.core.RepositoryReader.SnapshotFile;
import de.cuioss.git.document.store.RepositoryRegistry;
import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;
import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.URIish;
import org.jspecify.annotations.Nullable;

/**
 * The kinds of documents of an application, loaded from configuration only (GDR-FORMS-1): adding a kind of document
 * changes no code.
 * <p>
 * The configuration is the file {@value #FILE} at the root of a configuration directory
 * ({@link #fromDirectory(Path, RepositoryRegistry)}) or of a commit of a configuration repository
 * ({@link #fromRepository(Repository, String, RepositoryRegistry)}). Its key {@code kinds} lists the kinds in
 * order; each kind has the keys {@code id}, {@code repository}, {@code collection}, {@code schema}, {@code workflow},
 * the key {@code template} (required for a per-document kind, optional for a numbered one), the optional key
 * {@code numbering} with {@code prefix} and {@code digits} and the optional key {@code attachments} with
 * {@code max-size}, the largest attached file of the kind in bytes, which lowers {@code store.binaries.max-size} of the
 * store and never raises it ({@link Attachments}). A kind with {@code numbering} is a numbered kind. A key that
 * starts with {@code x-} is kept for the application, in the root and in the mapping of a kind, of {@code numbering}
 * and of {@code attachments}: the library accepts it with any value and reads none (GDR-FORMS-1).
 * <p>
 * The {@code id} of a kind is fixed once a document is saved under it (GDR-FORMS-15): every save records it in the
 * file of the document or entry as {@code gdr.kind}, and a stored document link names it. After a change of the id,
 * every document and entry saved under the former one is {@link StoreOutcome#MALFORMED} for each read that compares
 * the kind, a read of an earlier commit included, so no transition, stage operation, output check or listing works on
 * it, and every stored link to such a document names a kind the configuration no longer has. The library keeps no
 * former ids: an administrator who needs another name gives the kind another title in the application and keeps its
 * id.
 * <p>
 * A configuration the loader does not accept is the passed-on {@link StoreOutcome#MALFORMED}:
 * <ul>
 * <li>a file that is a symbolic link, or that is larger than {@value #MAX_FILE_BYTES} bytes; neither is read;</li>
 * <li>text that is not UTF-8, or not YAML of the JSON data model (see the position in the detail);</li>
 * <li>a missing key, an unknown key that does not start with {@code x-}, or a value of the wrong type;</li>
 * <li>an id or collection outside {@code [a-z0-9-]+}, or a duplicate id;</li>
 * <li>a repository alias the registry does not know;</li>
 * <li>a second kind with the repository and the collection of an earlier kind, whatever the numbering of either: the
 * two would share the branch namespace of the collection, and the branch of a numbered collection would conflict with
 * the document branches below the same name of a per-document collection; the repository is compared by its physical
 * repository, the remote the registry holds for the alias, parsed with JGit's {@code URIish} as the registry parses it
 * and normalised (scheme and host lower-cased, a default port dropped, a trailing {@code /} and {@code .git} removed,
 * the scp-like {@code host:path} read as {@code ssh://host/path}, a local path and its {@code file} URL one repository,
 * a plain local path taken literally, so a {@code #} in it is part of the path, no whitespace stripped, the path compared
 * case-insensitively), so two aliases with one collection are refused as well when their remotes differ only in the
 * spellings the key conflates: case, a default port, a trailing {@code .git} or {@code /}, the scp-like form, a
 * {@code file} URL, percent-encoding in a URL, a user, and for {@code http} and {@code https} a query or a
 * fragment; a relative and an absolute
 * path (outside the scp-like form), {@code ..} or doubled {@code /} segments, symbolic links, host aliases and
 * {@code https} against {@code ssh} are not conflated;</li>
 * <li>a {@code schema}, {@code template} or {@code workflow} that is not a relative path: a leading {@code /}, an
 * empty, {@code .} or {@code ..} segment, a backslash, or a control character;</li>
 * <li>a per-document kind without {@code template};</li>
 * <li>a {@code prefix} outside {@code [A-Za-z0-9_-]{0,16}}, which keeps a number safe in a reference name and a link,
 * or {@code digits} outside 1 to {@value #MAX_DIGITS}, the number of digits of the largest counter, a {@code long};</li>
 * <li>an {@code attachments.max-size} that is no whole number of at least 1.</li>
 * </ul>
 * The detail names the file and the key path and the rule ({@code kinds.yaml: kinds[1].template: missing key},
 * positions counted from 0), never a configured value (GDR-NFR-3). An I/O failure is the passed-on
 * {@link GitOutcome#FAILED}, naming the exception class only.
 *
 * @since 0.1
 */
public final class KindConfiguration {

    /** The name of the configuration file at the root of the directory or the commit. */
    public static final String FILE = "kinds.yaml";

    /** The largest configuration file the loader reads, in bytes (1 MiB); a larger file is refused unread. */
    public static final int MAX_FILE_BYTES = 1_048_576;

    /** The largest number of digits of a numbering: a counter is a {@code long}, whose largest value has 19 digits. */
    public static final int MAX_DIGITS = 19;

    private static final CuiLogger LOGGER = new CuiLogger(KindConfiguration.class);

    /** The form of an id and a collection: lower-case letters, digits and hyphens. */
    private static final Pattern NAME = Pattern.compile("[a-z0-9-]+");

    /** The form of a prefix: safe in a reference name and in a link, at most 16 characters. */
    private static final Pattern PREFIX_FORM = Pattern.compile("[A-Za-z0-9_-]{0,16}");

    /** The detail of a file larger than {@link #MAX_FILE_BYTES}. */
    private static final String TOO_LARGE = "too large, more than " + MAX_FILE_BYTES + " bytes";

    /** The top-level key. */
    private static final String KINDS = "kinds";

    private static final String ID = "id";
    private static final String REPOSITORY = "repository";
    private static final String COLLECTION = "collection";
    private static final String SCHEMA = "schema";
    private static final String TEMPLATE = "template";
    private static final String WORKFLOW = "workflow";
    private static final String NUMBERING = "numbering";
    private static final String PREFIX = "prefix";
    private static final String DIGITS = "digits";
    private static final String ATTACHMENTS = "attachments";
    private static final String MAX_SIZE = "max-size";

    /** The keys of a kind. */
    private static final Set<String> KIND_KEYS = Set.of(ID, REPOSITORY, COLLECTION, SCHEMA, TEMPLATE, WORKFLOW,
            NUMBERING, ATTACHMENTS);

    /** The keys of the attachments of a kind. */
    private static final Set<String> ATTACHMENTS_KEYS = Set.of(MAX_SIZE);

    /** The keys of a numbering. */
    private static final Set<String> NUMBERING_KEYS = Set.of(PREFIX, DIGITS);

    /** The rule of a key the library does not read and the file does not keep for the application. */
    private static final String UNKNOWN_KEY = ": unknown key";

    /** The prefix of the keys the file keeps for the application. */
    private static final String APPLICATION_PREFIX = "x-";

    private static final YamlReader YAML = new YamlReader();

    /** The leading {@code <scheme>://} of a remote, in any case. */
    private static final Pattern SCHEME = Pattern.compile("([A-Za-z][A-Za-z0-9+.-]*)://");

    /** The scheme of a local repository's key, and of a {@code file} URL. */
    private static final String FILE_SCHEME = "file";

    /** The scheme the scp-like {@code [user@]host:path} is read with. */
    private static final String SSH_SCHEME = "ssh";

    /** The schemes whose path ends at its first {@code ?} or {@code #}: a query or a fragment of a URL. */
    private static final Set<String> CUT_SCHEMES = Set.of("http", "https");

    /** The default port of each scheme a Git remote uses, dropped from a normalised remote. */
    private static final Map<String, Integer> DEFAULT_PORTS = Map.of("http", 80, "https", 443, SSH_SCHEME, 22,
            "git", 9418);

    /** The kinds by id, in configuration order. */
    private final Map<String, Kind> byId;

    private KindConfiguration(Map<String, Kind> byId) {
        this.byId = byId;
    }

    /**
     * Loads the kinds of documents from the file {@value #FILE} at the root of a directory. The file is not followed
     * when it is a symbolic link, and at most {@value #MAX_FILE_BYTES} bytes and one more are read from it.
     *
     * @param directory    the configuration directory
     * @param repositories the repository registry the alias of every kind must be found in
     * @return {@link FormsOutcome#OK} with the configuration; the passed-on {@link StoreOutcome#MALFORMED} for a
     *         missing file, a symbolic link, a file larger than {@value #MAX_FILE_BYTES} bytes or a configuration the
     *         loader does not accept; the passed-on {@link GitOutcome#FAILED} for an I/O failure
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FormsResult<KindConfiguration> fromDirectory(Path directory, RepositoryRegistry repositories) {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(repositories, "repositories");
        return fromDirectory(directory, registered(repositories));
    }

    /**
     * Loads the kinds of documents from the file {@value #FILE} at the root of a directory without a repository
     * registry, for a main class that reads a repository without the application ({@link ListDocuments}): every
     * {@code repository} of the form {@code [a-z0-9-]+}, the form of an alias of the registry, counts as known and as a
     * repository of its own, so two kinds may not share a collection under one alias. Every other rule is that of
     * {@link #fromDirectory(Path, RepositoryRegistry)}.
     *
     * @param directory the configuration directory
     * @return the result of {@link #fromDirectory(Path, RepositoryRegistry)}, {@code repository: unknown alias} for a
     *         {@code repository} outside that form
     */
    static FormsResult<KindConfiguration> fromDirectory(Path directory) {
        Objects.requireNonNull(directory, "directory");
        return fromDirectory(directory, alias -> NAME.matcher(alias).matches() ? Optional.of(alias)
                : Optional.empty());
    }

    /**
     * The aliases of a registry, each naming the physical repository the registry exposes for it: its remote
     * ({@code StoreRepository.remote()}), normalised by {@link #normalisedRemote(String)}, which parses it with JGit's
     * {@link URIish}, as the registry and {@code RemotePolicy.permits} do. Two aliases the registry holds for one remote
     * name one repository, so they share its branch namespace, also when their remotes differ only in a spelling the
     * key conflates (see {@link #normalisedRemote(String)}), a local path and its {@code file} URL included.
     */
    private static Aliases registered(RepositoryRegistry repositories) {
        return alias -> repositories.find(alias).map(found -> normalisedRemote(found.remote()));
    }

    private static FormsResult<KindConfiguration> fromDirectory(Path directory, Aliases aliases) {
        Path file = directory.resolve(FILE);
        if (Files.isSymbolicLink(file)) {
            return malformed("a symbolic link, not read");
        }
        byte[] content;
        try (SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.READ,
                     LinkOption.NOFOLLOW_LINKS); InputStream in = Channels.newInputStream(channel)) {
            content = in.readNBytes(MAX_FILE_BYTES + 1);
        } catch (NoSuchFileException _) {
            return malformed("missing file");
        } catch (IOException e) {
            return failed(e);
        }
        if (content.length > MAX_FILE_BYTES) {
            return malformed(TOO_LARGE);
        }
        return load(content, aliases, "directory " + directory);
    }

    /**
     * Loads the kinds of documents from the file {@value #FILE} at the root of a commit of a configuration repository.
     * The revision is resolved with {@link RepositoryReader#snapshot(Repository, String)} of {@code git-core}, and the
     * blob is read through the repository's JGit {@link ObjectReader}, only after its size, from
     * {@link ObjectLoader#getSize()}, is found to be at most {@value #MAX_FILE_BYTES} bytes.
     *
     * @param repository   the configuration repository
     * @param revision     a reference, by its short or full name, or a full commit id
     * @param repositories the repository registry the alias of every kind must be found in
     * @return {@link FormsOutcome#OK} with the configuration; the Git outcome of the snapshot passed on when the
     *         revision cannot be resolved; the passed-on {@link StoreOutcome#MALFORMED} for a missing file, a file
     *         larger than {@value #MAX_FILE_BYTES} bytes or a configuration the loader does not accept; the passed-on
     *         {@link GitOutcome#FAILED} for an I/O failure
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FormsResult<KindConfiguration> fromRepository(Repository repository, String revision,
            RepositoryRegistry repositories) {
        Objects.requireNonNull(repository, REPOSITORY);
        Objects.requireNonNull(revision, "revision");
        Objects.requireNonNull(repositories, "repositories");
        GitResult<Snapshot> snapshot = new RepositoryReader().snapshot(repository, revision, FILE);
        if (!snapshot.isOk()) {
            return FormsResult.passOn(StoreResult.passOn(snapshot));
        }
        Snapshot commit = Objects.requireNonNull(snapshot.value());
        // the file itself, as a regular or executable file: a symbolic link, a gitlink or a directory of that name is
        // no configuration
        Optional<SnapshotFile> file = commit.files().stream()
                .filter(found -> FILE.equals(found.path()) && found.kind().isFile()).findFirst();
        if (file.isEmpty()) {
            return malformed("missing file");
        }
        byte[] content;
        try (ObjectReader reader = repository.newObjectReader()) {
            ObjectLoader loader = reader.open(ObjectId.fromString(file.get().blobId()), Constants.OBJ_BLOB);
            // JGit 8.0.0 ObjectLoader.getBytes(int) refuses only a large object above the limit and returns a cached
            // one whole, so the size is checked first.
            if (loader.getSize() > MAX_FILE_BYTES) {
                return malformed(TOO_LARGE);
            }
            content = loader.getBytes(MAX_FILE_BYTES);
        } catch (IOException e) {
            return failed(e);
        }
        return load(content, registered(repositories), "commit " + commit.commitId());
    }

    /**
     * Decodes, reads and checks the configuration, and logs the loaded kinds.
     *
     * @param aliases the aliases the {@code repository} of a kind is looked up in
     */
    private static FormsResult<KindConfiguration> load(byte[] content, Aliases aliases, String source) {
        String text = YamlReader.decodeUtf8(content);
        if (text == null) {
            return malformed("not UTF-8");
        }
        FormsResult<Object> read = YAML.read(text);
        if (!read.isOk()) {
            return malformed(Objects.requireNonNull(read.detail()));
        }
        try {
            KindConfiguration configuration = new KindConfiguration(kinds(read.value(), aliases));
            LOGGER.info(GitFormsLogMessages.INFO.KINDS_LOADED, configuration.byId.size(), source);
            return FormsResult.ok(configuration);
        } catch (Malformed e) {
            return malformed(Objects.requireNonNull(e.getMessage()));
        }
    }

    /** Checks the root of the configuration and builds the kinds by id. */
    private static Map<String, Kind> kinds(@Nullable Object root, Aliases aliases) {
        Map<String, @Nullable Object> top = mapping(root, "the root", Set.of(KINDS));
        if (!(require(top, KINDS, KINDS) instanceof List<?> list)) {
            throw new Malformed(KINDS + ": not a list");
        }
        Map<String, Kind> byId = new LinkedHashMap<>();
        Set<List<String>> namespaces = new HashSet<>();
        for (int index = 0; index < list.size(); index++) {
            String path = KINDS + "[" + index + "]";
            Kind kind = kind(list.get(index), path, aliases);
            if (byId.putIfAbsent(kind.id(), kind) != null) {
                throw new Malformed(path + "." + ID + ": duplicate id");
            }
            // kind(...) has refused an unknown alias already
            String physical = aliases.physical(kind.repository())
                    .orElseThrow(() -> new Malformed(REPOSITORY + ": unknown alias"));
            if (!namespaces.add(List.of(physical, kind.collection()))) {
                throw new Malformed(path + "." + COLLECTION + ": a collection another kind of the same repository uses");
            }
        }
        return byId;
    }

    /**
     * The form of a remote two spellings of one repository share, derived from JGit's {@link URIish}, the parser the
     * registry and {@code RemotePolicy.permits} read a remote with, never from {@link java.net.URI}: a remote that
     * {@code java.net.URI} rejects, such as one with a space in its path, is normalised like any other.
     * <p>
     * The key conflates these spellings only: case, a default port, a trailing {@code .git} or {@code /}, the scp-like
     * form, a {@code file} URL of a local path, percent-encoding in a URL, a user, and for {@code http} and
     * {@code https} a query or a fragment. It
     * does not conflate a relative and an absolute path, {@code ..} or doubled {@code /} segments, symbolic links, host
     * aliases or {@code https} against {@code ssh}: each of these stays a remote of its own. The one exception is the
     * scp-like form, whose relative and absolute path are one key; no {@code RemotePolicy} permits such a remote, so the
     * registry holds none.
     * <p>
     * A local repository, a plain path or a {@code file} URL without a host, has the key {@code file:} and its path, so
     * {@code /repos/x} and {@code file:///repos/x} are one repository. JGit 8.0.0 takes a plain path literally (its
     * pattern {@code LOCAL_FILE}, no unescaping), so a {@code #} or {@code ?} in it is part of the path, and
     * {@code /repos/a#b} and {@code /repos/a} stay two repositories; it unescapes the path of a {@code file} URL
     * ({@code %20} is a space), as Git does. Any other remote has the key {@code <scheme>://<host>[:<port>]<path>}: the
     * scheme and the host lower-cased, the default port of the scheme dropped, the user dropped, the scp-like
     * {@code [user@]host:path}, which {@code URIish} reads with no scheme, read as {@code ssh://host/path}, and for
     * {@code http} and {@code https} the path cut at its first {@code ?} or {@code #} of the raw path, a query or a
     * fragment no Git server reads as part of the repository. In every key a trailing {@code /} and {@code .git} are
     * removed from the path, in any order, and the path is lower-cased. The path is compared case-insensitively on
     * purpose, the safe direction: two remotes a case-sensitive server tells apart are then refused as one namespace,
     * which costs a configuration a rename, while the opposite error would let two kinds share the branches of one
     * repository.
     * <p>
     * JGit 8.0.0 recognises a scheme in lower case only ({@code SCHEME_P} {@code [a-z][a-z0-9+-]+}) and would read
     * {@code HTTPS://host/x} as a relative local path, so the scheme is lower-cased before the remote is parsed. A remote
     * {@code URIish} does not parse, which the registry never holds, is compared lower-cased as it is.
     * <p>
     * The remote is not stripped: the registry holds it verbatim and parses it with {@code new URIish(remote)}, and the
     * key follows what the registry holds. JGit 8.0.0 {@code URIish(String)} trims nothing either, so whitespace stays
     * part of the remote: {@code /repos/x} and {@code "/repos/x "} are two local paths (its pattern {@code LOCAL_FILE}
     * keeps the trailing space in the path) and two repositories; {@code "https://host/x "} keeps the space in its path
     * (pattern {@code FULL_URI}); a remote with leading whitespace never matches {@code FULL_URI}, whose scheme starts at
     * the first character, so {@code " https://host/x"} is read as a relative local path, as the registry reads it, and
     * is not one repository with {@code https://host/x}; and the scp-like {@code " host:x"} keeps the space in its host
     * (pattern {@code RELATIVE_SCP_URI}), so it is not one repository with {@code host:x}.
     *
     * @param remote the remote as registered
     * @return the normalised form, used only for the comparison and never in a detail (GDR-NFR-3)
     */
    static String normalisedRemote(String remote) {
        String spelled = withLowerCaseScheme(remote);
        URIish uri;
        try {
            uri = new URIish(spelled);
        } catch (URISyntaxException | NumberFormatException _) {
            // JGit 8.0.0 throws NumberFormatException, not URISyntaxException, for a port beyond int
            return trimmedPath(spelled.toLowerCase(Locale.ROOT));
        }
        @Nullable String scheme = uri.getScheme();
        @Nullable String host = uri.getHost();
        String path = Objects.requireNonNullElse(uri.getPath(), "");
        if (host == null || host.isEmpty()) {
            String local = scheme == null || FILE_SCHEME.equals(scheme) ? FILE_SCHEME + ":" : scheme + "://";
            return local + trimmedPath(path.toLowerCase(Locale.ROOT));
        }
        String effective = scheme == null ? SSH_SCHEME : scheme;
        if (CUT_SCHEMES.contains(effective)) {
            try {
                path = Objects.requireNonNullElse(
                        uri.setRawPath(withoutQueryAndFragment(Objects.requireNonNullElse(uri.getRawPath(), "")))
                                .getPath(),
                        "");
            } catch (URISyntaxException _) {
                // the raw path parsed once already; a cut prefix of it unescapes as well
                return trimmedPath(spelled.toLowerCase(Locale.ROOT));
            }
        }
        if (!path.startsWith("/")) {
            path = "/" + path; // NOSONAR java:S1075 - the separator of a URI path, not a file-system delimiter
        }
        int port = uri.getPort();
        String lowerHost = host.toLowerCase(Locale.ROOT);
        String authority = port < 0 || port == DEFAULT_PORTS.getOrDefault(effective, -1) ? lowerHost
                : lowerHost + ":" + port;
        return effective + "://" + authority + trimmedPath(path.toLowerCase(Locale.ROOT));
    }

    /** A remote whose leading {@code <scheme>://} is lower-cased, as JGit 8.0.0 {@link URIish} requires. */
    private static String withLowerCaseScheme(String remote) {
        var scheme = SCHEME.matcher(remote);
        if (!scheme.lookingAt()) {
            return remote;
        }
        return scheme.group(1).toLowerCase(Locale.ROOT) + remote.substring(scheme.group(1).length());
    }

    /** A raw path before its first {@code ?} or {@code #}. */
    private static String withoutQueryAndFragment(String rawPath) {
        int end = rawPath.length();
        for (int i = 0; i < rawPath.length(); i++) {
            char c = rawPath.charAt(i);
            if (c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        return rawPath.substring(0, end);
    }

    /** A path without its trailing {@code /} and {@code .git}, in any order and repetition. */
    private static String trimmedPath(String path) {
        String trimmed = path;
        boolean changed = true;
        while (changed) {
            changed = false;
            if (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
                changed = true;
            }
            if (trimmed.endsWith(".git")) {
                trimmed = trimmed.substring(0, trimmed.length() - ".git".length());
                changed = true;
            }
        }
        return trimmed;
    }

    /** Checks one kind. */
    private static Kind kind(@Nullable Object entry, String path, Aliases aliases) {
        Map<String, @Nullable Object> keys = mapping(entry, path, KIND_KEYS);
        String id = name(keys, ID, path);
        String repository = string(keys, REPOSITORY, path);
        if (aliases.physical(repository).isEmpty()) {
            throw new Malformed(path + "." + REPOSITORY + ": unknown alias");
        }
        String collection = name(keys, COLLECTION, path);
        String schema = relativePath(keys, SCHEMA, path);
        String workflow = relativePath(keys, WORKFLOW, path);
        @Nullable String template = keys.containsKey(TEMPLATE) ? relativePath(keys, TEMPLATE, path) : null;
        @Nullable Numbering numbering = keys.containsKey(NUMBERING)
                ? numbering(keys.get(NUMBERING), path + "." + NUMBERING)
                : null;
        if (numbering == null && template == null) {
            throw new Malformed(path + "." + TEMPLATE + ": missing key, required for a per-document kind");
        }
        @Nullable Long attachmentsMaxSize = keys.containsKey(ATTACHMENTS)
                ? attachmentsMaxSize(keys.get(ATTACHMENTS), path + "." + ATTACHMENTS)
                : null;
        return new Kind(id, repository, collection, schema, template, workflow, numbering, attachmentsMaxSize);
    }

    /** Checks the attachments of a kind: the largest attached file in bytes, a whole number of at least 1. */
    private static Long attachmentsMaxSize(@Nullable Object entry, String path) {
        Map<String, @Nullable Object> keys = mapping(entry, path, ATTACHMENTS_KEYS);
        if (!(require(keys, MAX_SIZE, path + "." + MAX_SIZE) instanceof Long maxSize) || maxSize < 1) {
            throw new Malformed(path + "." + MAX_SIZE + ": not a number of bytes of at least 1");
        }
        return maxSize;
    }

    /** Checks the numbering of a kind. */
    private static Numbering numbering(@Nullable Object entry, String path) {
        Map<String, @Nullable Object> keys = mapping(entry, path, NUMBERING_KEYS);
        String prefix = anyString(keys, PREFIX, path);
        if (!PREFIX_FORM.matcher(prefix).matches()) {
            throw new Malformed(path + "." + PREFIX + ": not of the form " + PREFIX_FORM.pattern());
        }
        Object digits = require(keys, DIGITS, path + "." + DIGITS);
        if (!(digits instanceof Long count) || count < 1 || count > MAX_DIGITS) {
            throw new Malformed(path + "." + DIGITS + ": not an integer between 1 and " + MAX_DIGITS);
        }
        return new Numbering(prefix, count.intValue());
    }

    /**
     * Checks that a value is a mapping that holds no key outside the allowed ones and those kept for the application,
     * which start with {@value #APPLICATION_PREFIX}, and copies its allowed keys, each checked as a string, so that no
     * unchecked cast is needed; the mappings of the configuration are small.
     */
    private static Map<String, @Nullable Object> mapping(@Nullable Object value, String path, Set<String> allowed) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new Malformed(path + ": not a mapping");
        }
        Map<String, @Nullable Object> keys = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw new Malformed(path + UNKNOWN_KEY);
            }
            if (allowed.contains(key)) {
                keys.put(key, entry.getValue());
            } else if (!key.startsWith(APPLICATION_PREFIX)) {
                throw new Malformed(path + UNKNOWN_KEY);
            }
        }
        return keys;
    }

    /** The value of a required key; a key with the value {@code null} counts as missing. */
    private static Object require(Map<String, @Nullable Object> keys, String key, String path) {
        Object value = keys.get(key);
        if (value == null) {
            throw new Malformed(path + ": missing key");
        }
        return value;
    }

    /** The value of a required key that must be a string that is not blank. */
    private static String string(Map<String, @Nullable Object> keys, String key, String path) {
        String keyPath = path + "." + key;
        if (!(require(keys, key, keyPath) instanceof String text) || text.isBlank()) {
            throw new Malformed(keyPath + ": not a non-blank string");
        }
        return text;
    }

    /** The value of a required key that must be a string, which may be empty or blank. */
    private static String anyString(Map<String, @Nullable Object> keys, String key, String path) {
        String keyPath = path + "." + key;
        if (!(require(keys, key, keyPath) instanceof String text)) {
            throw new Malformed(keyPath + ": not a string");
        }
        return text;
    }

    /** The value of a required key that must be a name: lower-case letters, digits and hyphens. */
    private static String name(Map<String, @Nullable Object> keys, String key, String path) {
        String text = string(keys, key, path);
        if (!NAME.matcher(text).matches()) {
            throw new Malformed(path + "." + key + ": not of the form [a-z0-9-]+");
        }
        return text;
    }

    /**
     * The value of a required key that must be a relative path: not blank, no leading {@code /}, no empty, {@code .}
     * or {@code ..} segment, no backslash and no control character.
     */
    private static String relativePath(Map<String, @Nullable Object> keys, String key, String path) {
        String text = string(keys, key, path);
        String keyPath = path + "." + key;
        if (text.startsWith("/")) {
            throw new Malformed(keyPath + ": not a relative path, leading /");
        }
        if (text.indexOf('\\') >= 0) {
            throw new Malformed(keyPath + ": not a relative path, backslash");
        }
        if (text.chars().anyMatch(Character::isISOControl)) {
            throw new Malformed(keyPath + ": not a relative path, control character");
        }
        for (String segment : text.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new Malformed(keyPath + ": not a relative path, empty, . or .. segment");
            }
        }
        return text;
    }

    /** The passed-on {@link StoreOutcome#MALFORMED}, the detail starting with the file. */
    private static FormsResult<KindConfiguration> malformed(String problem) {
        return FormsResult.passOn(StoreResult.of(StoreOutcome.MALFORMED, FILE + ": " + problem));
    }

    /** The passed-on {@link GitOutcome#FAILED}, naming the exception class only. */
    private static FormsResult<KindConfiguration> failed(IOException e) {
        return FormsResult.passOn(StoreResult.passOn(GitResult.of(GitOutcome.FAILED,
                FILE + ": " + e.getClass().getSimpleName())));
    }

    /**
     * Returns the kinds of documents.
     *
     * @return the kinds in configuration order, unmodifiable
     */
    public List<Kind> kinds() {
        return List.copyOf(byId.values());
    }

    /**
     * Finds a kind of document by its id.
     *
     * @param id the id
     * @return the kind, or empty when no kind has that id
     */
    public Optional<Kind> find(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    /** The aliases the {@code repository} of a kind is looked up in. */
    @FunctionalInterface
    private interface Aliases {

        /**
         * The physical repository an alias names.
         *
         * @param alias the {@code repository} of a kind
         * @return a key that two aliases of one physical repository share, or empty for an alias that is not known
         */
        Optional<String> physical(String alias);
    }

    /** A configuration the loader does not accept, carrying the detail: the key path and the problem. */
    private static final class Malformed extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Malformed(String detail) {
            super(detail, null, false, false);
        }
    }
}
