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
package de.cuioss.git.document.directory;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RepositoryReader;
import de.cuioss.git.document.core.RepositoryReader.Snapshot;
import de.cuioss.git.document.core.RepositoryReader.SnapshotFile;
import de.cuioss.git.document.store.StoreResult;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * The tip of {@code refs/heads/main} of a bare clone: its commit id and its files, read through
 * {@link RepositoryReader#snapshot(Repository, String)} of {@code git-core}, and the bounded read of a file's content.
 * <p>
 * A clone without {@code main} has an empty tip: no commit and no file. Every blob is read only after
 * {@link ObjectLoader#getSize()} showed at most {@value DirectoryYaml#MAX_FILE_BYTES} bytes, since JGit 7.8.1
 * {@code ObjectLoader.getBytes(int)} returns a cached object whole whatever its limit (as {@code KindConfiguration} of
 * {@code git-forms} notes).
 * <p>
 * The tip is the {@link CatalogSnapshot.Source} {@link Catalogs} reads its catalogs from.
 *
 * @param repository the clone the tip was read from
 * @param commitId   the full id of the tip commit, or {@code null} when the clone has no {@code main}
 * @param files      the blob id of every regular and executable file of the tip, by its repository-relative path
 */
record MainTip(Repository repository, @Nullable String commitId, Map<String, String> files)
        implements CatalogSnapshot.Source {

    /** The full name of the branch read. */
    static final String MAIN = Constants.R_HEADS + "main";

    MainTip {
        Objects.requireNonNull(repository, "repository");
        files = Collections.unmodifiableMap(new LinkedHashMap<>(files));
    }

    /**
     * Reads the tip of {@code main} of a clone.
     *
     * @param repository the clone
     * @return {@link de.cuioss.git.document.store.StoreOutcome#OK} with the tip, empty when the clone has no
     *         {@code main}; or the passed-on Git outcome of the read, for example {@link GitOutcome#FAILED} naming the
     *         exception class
     * @throws NullPointerException if {@code repository} is {@code null}
     */
    static StoreResult<MainTip> read(Repository repository) {
        Objects.requireNonNull(repository, "repository");
        try {
            if (repository.exactRef(MAIN) == null) {
                return StoreResult.ok(new MainTip(repository, null, Map.of()));
            }
        } catch (IOException e) {
            return StoreResult.passOn(GitResult.of(GitOutcome.FAILED, MAIN + ": " + e.getClass().getSimpleName()));
        }
        GitResult<Snapshot> snapshot = new RepositoryReader().snapshot(repository, MAIN);
        if (!snapshot.isOk()) {
            return StoreResult.passOn(snapshot);
        }
        Snapshot commit = Objects.requireNonNull(snapshot.value());
        Map<String, String> files = new LinkedHashMap<>();
        for (SnapshotFile file : commit.files()) {
            files.put(file.path(), file.blobId());
        }
        return StoreResult.ok(new MainTip(repository, commit.commitId(), files));
    }

    /**
     * Reads the content of a file of the tip, bounded.
     *
     * @param path the repository-relative path
     * @return the content, or empty when the file is larger than {@value DirectoryYaml#MAX_FILE_BYTES} bytes; the
     *         content is not read then
     * @throws IOException          if the blob cannot be read
     * @throws NullPointerException if {@code path} is {@code null}
     * @throws IllegalArgumentException if the tip holds no file at {@code path}
     */
    @Override
    public Optional<byte[]> content(String path) throws IOException {
        String blobId = files.get(Objects.requireNonNull(path, "path"));
        if (blobId == null) {
            throw new IllegalArgumentException("no file at the path");
        }
        try (ObjectReader reader = repository.newObjectReader()) {
            ObjectLoader loader = reader.open(ObjectId.fromString(blobId), Constants.OBJ_BLOB);
            if (loader.getSize() > DirectoryYaml.MAX_FILE_BYTES) {
                return Optional.empty();
            }
            return Optional.of(loader.getBytes(DirectoryYaml.MAX_FILE_BYTES));
        }
    }

    /**
     * Returns the blob id of a file of the tip, which a later read compares to reuse what it parsed of an unchanged
     * file; no object is read.
     *
     * @param path the repository-relative path
     * @return the full blob id, or {@code null} when the tip holds no regular or executable file at {@code path}
     */
    @Override
    @Nullable
    public String blobId(String path) {
        return files.get(path);
    }

    /**
     * Returns the blob id of every file of the tip below a directory, at any depth; no object is read.
     *
     * @param directory the repository-relative directory
     * @return the full blob id by repository-relative path, in the order of {@link #files()}, possibly none
     * @throws NullPointerException if {@code directory} is {@code null}
     */
    @Override
    public Map<String, String> blobIds(String directory) {
        String prefix = Objects.requireNonNull(directory, "directory") + "/";
        Map<String, String> below = new LinkedHashMap<>();
        files.forEach((path, blobId) -> {
            if (path.startsWith(prefix)) {
                below.put(path, blobId);
            }
        });
        return below;
    }

    /**
     * Tells whether the tip holds a file at a path.
     *
     * @param path the repository-relative path
     * @return whether a regular or executable file lies there
     */
    boolean has(String path) {
        return files.containsKey(path);
    }

    /**
     * Renders the commit id and the number of files, never a path or content.
     *
     * @return the rendering
     */
    @Override
    public String toString() {
        return "MainTip[commitId=" + commitId + ", files=" + files.size() + "]";
    }
}
