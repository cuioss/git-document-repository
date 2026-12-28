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
package de.cuioss.git.document.store;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;


import de.cuioss.tools.logging.CuiLogger;
import org.eclipse.jgit.lib.Constants;
import org.jspecify.annotations.Nullable;

/**
 * Removes the lock files of references a process that ended left in a bare clone (GDR-STORE-26; checked against JGit
 * 8.0.0).
 * <p>
 * JGit locks a reference with a file beside it, the name of the reference file followed by {@code .lock}
 * ({@code LockFile.getLockFile}, {@code RefDirectoryUpdate.tryLock}), and the packed references with
 * {@code packed-refs.lock} ({@code RefDirectory.lockPackedRefs}). It removes the file when the update ends, so a
 * process killed in between leaves it, and nothing removes it afterwards: every later update of that reference is
 * refused, a fetch that has to move the branch ends as a failure, and with {@code packed-refs.lock} every expiry.
 * <p>
 * The clone is the cache of one process (ADR-0002), and {@link #remove} runs at the opening of the first writer of a
 * clone in the JVM ({@link RepositoryGuard#atFirstOpen}), before that writer reads or moves a reference: no operation
 * of this process holds a lock then, so a lock file found is a leftover. The opening of an existing clone fetches
 * nothing before it ({@code JGitRepositoryOperations.cloneIfMissing} only opens it), so no background collection of
 * JGit runs either: {@code Transport.fetch} starts one after a fetch only ({@code FileRepository.autoGC}), and for a
 * clone made by this opening it finds nothing to collect ({@code GC.needGc}) and takes no lock of a reference.
 * <p>
 * Covered are {@code packed-refs.lock} in the git directory and every regular file below {@code refs/} whose name
 * ends with {@code .lock}, which no reference can be named (Git and JGit refuse a reference name with that ending). A
 * symbolic link is neither removed nor followed. Not covered are {@code gc.pid}, {@code gc.log.lock},
 * {@code config.lock}, {@code HEAD.lock}, {@code shallow.lock} and the temporary files below {@code objects/}.
 * <p>
 * A second process that writes to the same clone, which the store does not support, would lose a lock it holds: its
 * update then fails when it finds its lock file gone, or two updates of one reference run without excluding each
 * other.
 * <p>
 * The log names the number of files and where they lay, {@code packed-refs.lock} or the prefix below {@code refs/},
 * never the name of a reference, which holds a document id or the pseudonym of a user (GDR-NFR-3).
 */
final class LeftoverLocks {

    private static final CuiLogger LOGGER = new CuiLogger(LeftoverLocks.class);

    /** The lock file of the packed references, in the git directory. */
    static final String PACKED_REFS_LOCK = Constants.PACKED_REFS + Constants.LOCK_SUFFIX;

    private LeftoverLocks() {
    }

    /**
     * Removes the lock files of references in a clone and logs what it removed, one warning per place. A file or a
     * directory that cannot be inspected or removed is logged once, by the class of its exception, and the search goes
     * on with the others; nothing is thrown for it.
     *
     * @param alias        the alias of the repository, named by the log
     * @param gitDirectory the git directory of the clone
     * @throws NullPointerException if an argument is {@code null}
     */
    static void remove(String alias, Path gitDirectory) {
        Objects.requireNonNull(alias, "alias");
        Objects.requireNonNull(gitDirectory, "gitDirectory");
        var search = new Search(gitDirectory.resolve(Constants.R_REFS));
        search.removeIfLock(gitDirectory.resolve(PACKED_REFS_LOCK), PACKED_REFS_LOCK);
        var refs = search.inspect(search.refs);
        if (refs != null && refs.isDirectory()) {
            try {
                Files.walkFileTree(search.refs, search);
            } catch (IOException e) {
                search.failed(e);
            }
        }
        search.removed.forEach((place, count) ->
                LOGGER.warn(GitStoreLogMessages.WARN.LEFTOVER_LOCKS_REMOVED, count, alias, place));
        if (search.failure != null) {
            LOGGER.warn(GitStoreLogMessages.WARN.LEFTOVER_LOCKS_NOT_REMOVED, alias, search.failure);
        }
    }

    /** The walk below {@code refs/}: what it removed, by place, and the class of the first failure. */
    private static final class Search extends SimpleFileVisitor<Path> {

        private final Path refs;
        private final Map<String, Integer> removed = new TreeMap<>();
        private @Nullable String failure;

        private Search(Path refs) {
            this.refs = refs;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
            if (attributes.isRegularFile() && file.getFileName().toString().endsWith(Constants.LOCK_SUFFIX)) {
                removeIfLock(file, place(file));
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException e) {
            failed(e);
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException e) {
            if (e != null) {
                failed(e);
            }
            return FileVisitResult.CONTINUE;
        }

        /** Removes a regular file, never a link or a directory, and counts it at its place. */
        private void removeIfLock(Path file, String place) {
            var attributes = inspect(file);
            if (attributes == null || !attributes.isRegularFile()) {
                return;
            }
            try {
                if (Files.deleteIfExists(file)) {
                    removed.merge(place, 1, Integer::sum);
                }
            } catch (IOException e) {
                failed(e);
            }
        }

        /**
         * Reads the attributes of a path without following a link. {@code Files.isRegularFile} and
         * {@code Files.isDirectory} answer {@code false} for a path they cannot inspect, which would pass for a
         * missing one.
         *
         * @return the attributes, or {@code null} for a missing path and for one that cannot be inspected, which is
         *         recorded as a failure
         */
        private @Nullable BasicFileAttributes inspect(Path path) {
            try {
                return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (NoSuchFileException _) {
                return null;
            } catch (IOException e) {
                failed(e);
                return null;
            }
        }

        /** The prefix a lock file lies below: {@code refs/} and its first directory, such as {@code refs/heads/}. */
        private String place(Path file) {
            Path relative = refs.relativize(file);
            return relative.getNameCount() < 2 ? Constants.R_REFS : Constants.R_REFS + relative.getName(0) + '/';
        }

        private void failed(IOException e) {
            if (failure == null) {
                failure = e.getClass().getSimpleName();
            }
        }
    }
}
