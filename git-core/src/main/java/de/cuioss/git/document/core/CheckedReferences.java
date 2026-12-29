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

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystemLoopException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;


import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The checked listing of references behind {@link RepositoryReader#references(Repository, String)} (GDR-CORE-23;
 * checked against the source of JGit 8.0.0.202612020050-r, {@code org/eclipse/jgit/internal/storage/file/RefDirectory.java}).
 * <p>
 * JGit lists the loose references of a repository in the {@code files} format without an error for what it cannot use.
 * {@code RefDirectory.LooseScanner.scanTree} (lines 505-525) lists a directory with {@code File.list} and takes the
 * {@code null} of a directory that cannot be listed for an empty one; {@code LooseScanner.scanOne} (lines 551-555)
 * catches every {@code IOException} of {@code scanRef}, which answers {@code null} for a file that is empty or shorter
 * than an object id (lines 1299-1300, 1322-1323) and throws for one that cannot be read or holds no object id. Such a
 * reference is then missing from the answer, or answered with the older value of {@code packed-refs}.
 * <p>
 * The listing therefore walks the directory of the prefix with an API that throws ({@link Files#walkFileTree}), before
 * it asks JGit, and requires JGit to answer every file it saw as a loose reference. A file JGit does not answer so is
 * looked at once more, by its name: a reference that was deleted or packed between the two reads has no file any more,
 * one that was written between them is answered now, and neither is a fault. A file that is still there and still no
 * loose reference ends the listing with a {@link ReferenceListingException}, as does a file the walk found without the
 * right to read it and that is still so after the answer of JGit, whatever JGit answered for it: JGit answers a file it
 * read before from its memory while the file is unchanged. A reference created after the walk is in
 * the answer of JGit and needs no file in the walk. A name that ends with {@code .lock} is skipped, as JGit skips it
 * ({@code LockFile.FILTER} in {@code scanTree}), a symbolic link is followed, as {@code File.list} and
 * {@code File.isDirectory} follow it, and a symbolic reference whose target is missing counts as answered: JGit drops
 * it from a listing (lines 409-423) and answers it by its name.
 * <p>
 * Only the references below {@code refs/} of a repository with a directory are checked. A repository without one, as
 * an in-memory repository, and one in the {@code reftable} format ({@code core.repositoryFormatVersion} of at least 1
 * and {@code extensions.refStorage} naming {@code reftable}, the rule of {@code FileRepository}) keep the answer of
 * JGit: neither keeps a loose reference file.
 * <p>
 * The cost is one walk of the directory of the prefix per call, which reads the attributes of every entry, asks for
 * every file whether it can be read and opens no file, beside the scan JGit makes of the same directory.
 */
final class CheckedReferences {

    /** How often a file JGit did not answer is looked at before it is a fault. */
    private static final int LOOKS = 2;

    /** The start of the message of a walk that failed, before the class of its exception. */
    static final String NOT_LISTED = Constants.R_REFS + ": a directory cannot be listed or an entry not inspected: ";

    /** The message of a loose reference file JGit does not answer. */
    static final String NOT_ANSWERED = Constants.R_REFS + ": a loose reference file is no reference";

    /** The message of a {@code packed-refs} file that is empty, cut off or without its header line. */
    static final String PACKED_DAMAGED = Constants.PACKED_REFS + ": the file is empty, cut off or without its header";

    /** The start of the message of a {@code packed-refs} file that cannot be read, before the class of its exception. */
    static final String PACKED_NOT_READ = Constants.PACKED_REFS + ": the file cannot be read: ";

    /** The start of the first line of {@code packed-refs}, as JGit 8.0.0 {@code RefDirectory.PACKED_REFS_HEADER}. */
    private static final byte[] PACKED_HEADER = "# pack-refs with:".getBytes(StandardCharsets.US_ASCII);

    private CheckedReferences() {
        // static members only
    }

    /**
     * The references whose name starts with a prefix.
     *
     * @param repository the repository
     * @param prefix     the prefix of the names, such as {@code refs/heads/}; empty for every reference
     * @return the references JGit answers
     * @throws ReferenceListingException if a directory cannot be listed or a loose reference file is no reference
     * @throws IOException               if JGit fails to read the references
     * @throws IllegalArgumentException  if a segment of the prefix is {@code .} or {@code ..}
     */
    static List<Ref> below(Repository repository, String prefix) throws IOException {
        ReferenceListing listing = listing(repository, prefix);
        if (!listing.damaged().isEmpty()) {
            throw new ReferenceListingException(NOT_ANSWERED);
        }
        return listing.references();
    }

    /**
     * The references whose name starts with a prefix, and beside them the names of the loose reference files that
     * are no reference, for a caller that holds each name for itself. Every other fault ends it as it ends
     * {@link #below}: a directory that cannot be listed names no reference, and a damaged {@code packed-refs} may
     * lack any.
     *
     * @param repository the repository
     * @param prefix     the prefix of the names, such as {@code refs/heads/}; empty for every reference
     * @return the references JGit answers and the sorted names of the damaged files
     * @throws ReferenceListingException if a directory cannot be listed or {@code packed-refs} is damaged
     * @throws IOException               if JGit fails to read the references
     * @throws IllegalArgumentException  if a segment of the prefix is {@code .} or {@code ..}
     */
    static ReferenceListing listing(Repository repository, String prefix) throws IOException {
        requireReferenceSegments(prefix);
        @Nullable File common = repository.getCommonDirectory();
        if (common == null || isReftable(repository)) {
            return new ReferenceListing(answer(repository, prefix), List.of());
        }
        Path refs = common.toPath().resolve(Constants.R_REFS);
        requirePackedRefs(common.toPath());
        LooseNames walked = looseNames(refs, prefix);
        Set<String> loose = walked.found;
        List<Ref> answered = answer(repository, prefix);
        for (Ref ref : answered) {
            if (ref.getStorage().isLoose()) {
                loose.remove(ref.getName());
            }
        }
        Set<String> damaged = new TreeSet<>();
        for (String name : loose) {
            // a file whose name can be no reference name, as .DS_Store, is a foreign file and no reference
            if (Repository.isValidRefName(name) && !answeredOrGone(repository, refs, name)) {
                damaged.add(name);
            }
        }
        damaged.addAll(unreadable(refs, walked.unreadable));
        return new ReferenceListing(answered, List.copyOf(damaged));
    }

    /**
     * The reference of one full name, or none, with the check of the listing on the file of that name alone. JGit
     * 8.0.0 {@code RefDirectory.exactRef} (lines 347-353, {@code readRef} lines 1223-1257) answers the value of
     * {@code packed-refs}, or none, for a loose file that is empty or shorter than an object id, and throws for one
     * it cannot read or that holds no object id. A file of the name that is there and that JGit does not answer as a
     * loose reference therefore ends the lookup, as does one that may not be read, and a damaged {@code packed-refs}.
     * A failure of JGit while the file is there ends it the same way, without a second look; a file JGit answers
     * differently than the check sees it is looked at once more, since it may have been written, deleted or packed in
     * between. No other reference file is looked at.
     * <p>
     * A name that is no valid reference name below {@code refs/}, as {@code HEAD}, a repository without a directory
     * and one in the {@code reftable} format keep the answer of JGit.
     *
     * @param repository the repository
     * @param name       the full name of the reference
     * @return the reference JGit answers, or {@code null} when there is none
     * @throws ReferenceListingException if the file of the name is there and is no reference, a directory above it
     *                                   cannot be inspected, or {@code packed-refs} is damaged
     * @throws IOException               if JGit fails to read the reference for another reason
     */
    static @Nullable Ref exact(Repository repository, String name) throws IOException {
        RefDatabase references = repository.getRefDatabase();
        @Nullable File common = repository.getCommonDirectory();
        if (common == null || isReftable(repository) || !name.startsWith(Constants.R_REFS)
                || !Repository.isValidRefName(name)) {
            return references.exactRef(name);
        }
        Path refs = common.toPath().resolve(Constants.R_REFS);
        Path file = file(refs, name);
        requirePackedRefs(common.toPath());
        for (int look = 0; look < LOOKS; look++) {
            @Nullable Ref ref;
            try {
                ref = references.exactRef(name);
            } catch (IOException e) {
                if (isGone(refs, file)) {
                    // no file of this name: the failure is of another part of the reference database
                    throw e;
                }
                break;
            }
            // a second look: the file may have been written, deleted or packed between the answer and this check
            if (isGone(refs, file) || isReadableLoose(ref, file)) {
                return ref;
            }
        }
        throw new ReferenceListingException(NOT_ANSWERED);
    }

    /**
     * Removes the loose reference file of a name that is no reference, for a caller a person asked to give the
     * reference up. JGit 8.0.0 cannot delete such a file: {@code RefDirectory.newUpdate} reads the reference first,
     * which throws for a file without an object id, and takes an empty file for no reference, whose deletion
     * {@code RefDirectoryUpdate.doDelete} then skips. The file is removed under the lock file of the reference, the
     * lock JGit takes ({@code <file>.lock}, created exclusively), and only when it is still no reference then; a file
     * that cannot be read is left, since it may hold a reference, and an entry of {@code packed-refs} of that name
     * stays and is answered afterwards.
     *
     * @param repository the repository
     * @param name       the full name of the reference
     * @return whether a file that is no reference was removed; {@code false} when the name has none or one that
     *         cannot be read, also for a name
     *         outside {@code refs/}, a repository without a directory and one in the {@code reftable} format
     * @throws IOException if the reference is locked by another writer, or the file cannot be removed
     */
    static boolean removeDamaged(Repository repository, String name) throws IOException {
        @Nullable File common = repository.getCommonDirectory();
        if (common == null || isReftable(repository) || !name.startsWith(Constants.R_REFS)
                || !Repository.isValidRefName(name)) {
            return false;
        }
        Path refs = common.toPath().resolve(Constants.R_REFS);
        Path file = file(refs, name);
        // a file that cannot be read may hold a reference: it is left to who can give the right back
        if (isGone(refs, file) || !Files.isReadable(file) || isReadableLoose(answered(repository, name), file)) {
            return false;
        }
        Path lock = file.resolveSibling(file.getFileName() + Constants.LOCK_SUFFIX);
        Files.createFile(lock);
        try {
            if (isGone(refs, file) || isReadableLoose(answered(repository, name), file) || holdsReference(file)) {
                return false;
            }
            Files.delete(file);
            return true;
        } finally {
            Files.deleteIfExists(lock);
        }
    }

    /**
     * Whether a file holds a reference by its content, a full object id or a symbolic target: such a file is never
     * removed, also when JGit failed to answer it for another reason. A longer file holds none.
     */
    private static boolean holdsReference(Path file) throws IOException {
        if (Files.size(file) > MAX_REFERENCE_BYTES) {
            return false;
        }
        String content = Files.readString(file, StandardCharsets.ISO_8859_1).strip();
        return content.startsWith(SYMBOLIC) || GitIdentity.isFullCommitId(content);
    }

    /** The reference JGit answers for a name, or {@code null} when it answers none or cannot read the file. */
    private static @Nullable Ref answered(Repository repository, String name) {
        try {
            return repository.getRefDatabase().exactRef(name);
        } catch (IOException _) {
            return null;
        }
    }

    private static boolean isReadableLoose(@Nullable Ref ref, Path file) {
        return ref != null && ref.getStorage().isLoose() && Files.isReadable(file);
    }

    /**
     * Requires a {@code packed-refs} file that is there to be whole by its form: it starts with the header line and
     * ends with a line feed. JGit 8.0.0 writes the header and a line feed after every line whenever it writes the
     * file ({@code org/eclipse/jgit/lib/PackedRefsWriter.java} lines 145-177) and never removes it: the deletion of
     * the last packed reference writes the header alone ({@code RefDirectory.delete}, lines 703-760), as Git 2.56.1
     * does. Its reader takes an empty file for one without a reference and a file cut off within a name for a shorter
     * name ({@code RefDirectory.parsePackedRefs}, lines 1110-1177). A repository that never packed has no file, which
     * is healthy; a file cut off exactly after a line cannot be told from a whole one.
     * <p>
     * The file is replaced by a rename, so a read beside a writer sees a whole file. The cost is one read of its
     * first bytes and of its last one.
     */
    private static void requirePackedRefs(Path common) throws ReferenceListingException {
        Path packed = common.resolve(Constants.PACKED_REFS);
        boolean whole;
        try (SeekableByteChannel channel = Files.newByteChannel(packed)) {
            long size = channel.size();
            ByteBuffer head = ByteBuffer.allocate(PACKED_HEADER.length);
            while (head.hasRemaining() && channel.read(head) >= 0) {
                // read on until the header is complete or the file ends
            }
            ByteBuffer last = ByteBuffer.allocate(1);
            if (size > 0) {
                channel.position(size - 1);
                channel.read(last);
            }
            whole = Arrays.equals(head.array(), PACKED_HEADER) && last.position() == 1 && last.get(0) == '\n';
        } catch (NoSuchFileException _) {
            // a repository that never packed a reference
            return;
        } catch (IOException e) {
            // the message of the exception names a path: its class alone
            throw new ReferenceListingException(PACKED_NOT_READ + e.getClass().getSimpleName());
        }
        if (!whole) {
            throw new ReferenceListingException(PACKED_DAMAGED);
        }
    }

    /**
     * Above this length a loose file is read as no reference: JGit 8.0.0 reads that many bytes of one
     * ({@code RefDirectory.scanRef}, line 1275).
     */
    private static final long MAX_REFERENCE_BYTES = 4096;

    /** The start of a symbolic reference file. */
    private static final String SYMBOLIC = "ref: ";

    private static void requireReferenceSegments(String prefix) {
        for (String segment : prefix.split("/")) {
            if (".".equals(segment) || "..".equals(segment)) {
                throw new IllegalArgumentException("prefix: a segment is no part of a reference name");
            }
        }
    }

    /**
     * The files the walk could not read that are neither readable nor gone by now. JGit 8.0.0 answers a file it read
     * before from its memory while the snapshot of the file is unchanged ({@code RefDirectory.scanRef} lines
     * 1267-1271), and rights are no part of a snapshot, so whether a file can be read is asked of the file.
     */
    private static Set<String> unreadable(Path refs, Set<String> unreadable) throws IOException {
        Set<String> still = new TreeSet<>();
        for (String name : unreadable) {
            Path file = file(refs, name);
            if (Repository.isValidRefName(name) && !Files.isReadable(file) && !isGone(refs, file)) {
                still.add(name);
            }
        }
        return still;
    }

    private static List<Ref> answer(Repository repository, String prefix) throws IOException {
        RefDatabase references = repository.getRefDatabase();
        return prefix.isEmpty() ? references.getRefs() : references.getRefsByPrefix(prefix);
    }

    /**
     * Tells whether the references are kept in the {@code reftable} format, which has no loose reference file, by the
     * rule of JGit 8.0.0 {@code FileRepository}: {@code core.repositoryFormatVersion} of at least 1 and
     * {@code extensions.refStorage} naming {@code reftable}, case ignored.
     */
    private static boolean isReftable(Repository repository) {
        var config = repository.getConfig();
        return config.getLong(ConfigConstants.CONFIG_CORE_SECTION, null,
                ConfigConstants.CONFIG_KEY_REPO_FORMAT_VERSION, 0) >= 1
                && ConfigConstants.CONFIG_REF_STORAGE_REFTABLE.equalsIgnoreCase(config.getString(
                ConfigConstants.CONFIG_EXTENSIONS_SECTION, null, ConfigConstants.CONFIG_KEY_REF_STORAGE));
    }

    /**
     * The names of the loose reference files whose name starts with the prefix. JGit scans the directory the prefix
     * names up to its last slash ({@code RefDatabase.getRefsByPrefix}); the walk starts there too.
     */
    private static LooseNames looseNames(Path refs, String prefix) throws ReferenceListingException {
        Path start = refs;
        if (prefix.startsWith(Constants.R_REFS)) {
            String directory = prefix.substring(Constants.R_REFS.length(), prefix.lastIndexOf('/') + 1);
            for (String segment : directory.split("/")) {
                start = segment.isEmpty() ? start : start.resolve(segment);
            }
        }
        var names = new LooseNames(refs, prefix);
        try {
            if (isDirectoryBelow(refs, start)) {
                Files.walkFileTree(start, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, names);
            }
        } catch (IOException e) {
            // the message of the exception names a path, and with it a reference: its class alone
            throw new ReferenceListingException(NOT_LISTED + e.getClass().getSimpleName());
        }
        return names;
    }

    private static Path file(Path refs, String name) {
        return refs.resolve(name.substring(Constants.R_REFS.length()));
    }

    /**
     * Tells whether every directory from {@code refs/} down to the start of the walk is one. A missing one, and a file
     * in the place of one, as a reference whose name is the start of the prefix, hold no reference below the prefix.
     *
     * @throws IOException if one of them cannot be inspected
     */
    private static boolean isDirectoryBelow(Path refs, Path start) throws IOException {
        Path current = refs;
        for (Path segment : refs.relativize(start)) {
            if (!isDirectory(current)) {
                return false;
            }
            current = current.resolve(segment);
        }
        return isDirectory(current);
    }

    /**
     * Tells whether a path is a directory. One that does not exist is none, and neither is one below a file: a
     * reference may take the place of the directory above between two of these questions, which the JDK reports as a
     * {@link NoSuchFileException}, a {@link NotDirectoryException} or a plain {@link FileSystemException}, so for
     * the last the directories above are asked, at every level. A path that may not be read and a loop of links stay failures.
     */
    private static boolean isDirectory(Path path) throws IOException {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class).isDirectory();
        } catch (NoSuchFileException | NotDirectoryException _) {
            return false;
        } catch (FileSystemException e) {
            boolean classified = e instanceof AccessDeniedException || e instanceof FileSystemLoopException;
            if (!classified && isBelowAFile(path)) {
                return false;
            }
            throw e;
        }
    }

    /** Tells whether a directory above a path, at any level, is a regular file. */
    private static boolean isBelowAFile(Path path) {
        for (@Nullable Path above = path.getParent(); above != null; above = above.getParent()) {
            if (Files.isRegularFile(above)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Looks once more at a file JGit did not answer as a loose reference: it is no fault when JGit answers it by its
     * name now, since it was written between the two reads, or when the file is gone, since it was deleted or packed
     * between them, also when a reference took the place of one of its directories. Both are asked twice, since the
     * file may change between the two questions as well.
     *
     * @throws ReferenceListingException if a directory above the file cannot be inspected
     */
    private static boolean answeredOrGone(Repository repository, Path refs, String name)
            throws ReferenceListingException {
        Path file = file(refs, name);
        for (int look = 0; look < LOOKS; look++) {
            if (isLoose(repository, name) || isGone(refs, file)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether a reference file is gone: it does not exist, a directory took its place, as when the reference
     * was deleted and one below its name created, or a directory above it is none.
     */
    private static boolean isGone(Path refs, Path file) throws ReferenceListingException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS) || Files.isDirectory(file)) {
            return true;
        }
        try {
            @Nullable Path parent = file.getParent();
            return parent != null && !isDirectoryBelow(refs, parent);
        } catch (IOException e) {
            throw new ReferenceListingException(NOT_LISTED + e.getClass().getSimpleName());
        }
    }

    /**
     * Tells whether JGit answers a name as a loose reference. JGit 8.0.0 {@code RefDirectory.exactRef} answers the
     * value of {@code packed-refs}, or none, for a file {@code scanRef} takes for no reference and throws for a file
     * it cannot read or that holds no object id; each is a reference that is not loose.
     */
    private static boolean isLoose(Repository repository, String name) {
        try {
            @Nullable Ref ref = repository.getRefDatabase().exactRef(name);
            return ref != null && ref.getStorage().isLoose();
        } catch (IOException _) {
            // not answered: the caller then asks whether the file is still there
            return false;
        }
    }

    /**
     * Collects the names of the files below {@code refs/} that start with the prefix. An entry that is gone when it is
     * inspected was deleted meanwhile and is skipped; every other failure, as of a directory that cannot be opened,
     * ends the walk.
     */
    private static final class LooseNames extends SimpleFileVisitor<Path> {

        private final Path refs;
        private final String prefix;
        private final Set<String> found = new HashSet<>();
        private final Set<String> unreadable = new HashSet<>();

        LooseNames(Path refs, String prefix) {
            this.refs = refs;
            this.prefix = prefix;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
            return isLock(dir) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
            if (!isLock(file)) {
                var name = new StringBuilder(Constants.R_REFS);
                for (Path segment : refs.relativize(file)) {
                    name.append(segment).append('/');
                }
                name.setLength(name.length() - 1);
                if (name.indexOf(prefix) == 0) {
                    found.add(name.toString());
                    if (!Files.isReadable(file)) {
                        unreadable.add(name.toString());
                    }
                }
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException failure) throws IOException {
            if (isLock(file) || isGoneSinceListed(file, failure)) {
                return FileVisitResult.CONTINUE;
            }
            throw failure;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path dir, @Nullable IOException failure) throws IOException {
            if (failure != null && !isGoneSinceListed(dir, failure)) {
                throw failure;
            }
            return FileVisitResult.CONTINUE;
        }

        /**
         * Tells whether an entry failed because it is gone since it was listed: it does not exist, or a directory above
         * it is none, as when a reference took the place of that directory. The JDK reports the second as a
         * {@link NotDirectoryException} or as a plain {@code FileSystemException}, so the directories are asked.
         *
         * @throws IOException if a directory above the entry cannot be inspected
         */
        private boolean isGoneSinceListed(Path entry, IOException failure) throws IOException {
            if (failure instanceof NoSuchFileException || failure instanceof NotDirectoryException) {
                return true;
            }
            @Nullable Path parent = entry.getParent();
            return parent != null && !isDirectoryBelow(refs, parent);
        }

        private static boolean isLock(Path path) {
            @Nullable Path name = path.getFileName();
            return name != null && name.toString().endsWith(Constants.LOCK_SUFFIX);
        }
    }
}
