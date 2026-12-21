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
import java.util.concurrent.atomic.AtomicReference;


import org.eclipse.jgit.internal.storage.file.FileRepository;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.Repository;
import org.jspecify.annotations.Nullable;

/**
 * A second JGit repository over the bare clone of a writer whose reference reads throw a planted unchecked exception
 * on demand, so that an unchecked exception arises inside the read of the tip of {@code main} itself. JGit 8.0.0
 * {@code org.eclipse.jgit.lib.Repository.exactRef(String)} is final and returns
 * {@code getRefDatabase().exactRef(name)}, so overriding {@link #getRefDatabase()} reaches every such read (checked
 * against the sources of {@code org.eclipse.jgit} 8.0.0.202612020050-r). It stays written by hand: it is a real repository over the clone's directory that reads every object and reference as
 * the clone does until the exception is planted, and a mock of {@code FileRepository} would answer none of those reads.
 */
final class ThrowingClone extends FileRepository {

    private final AtomicReference<@Nullable IllegalStateException> planted = new AtomicReference<>();

    /**
     * Opens the directory of the clone a second time.
     *
     * @param clone the bare clone of the writer
     * @throws IOException if the directory cannot be opened as a repository
     */
    ThrowingClone(Repository clone) throws IOException {
        super(clone.getDirectory());
    }

    /**
     * Makes every reference read throw the exception until {@link #heal()}.
     *
     * @param exception the exception to throw
     */
    void plant(IllegalStateException exception) {
        planted.set(exception);
    }

    /** Lets every reference read succeed again. */
    void heal() {
        planted.set(null);
    }

    @Override
    // the @NonNull reported is JGit's annotation on the overridden Repository method; this source declares none
    @SuppressWarnings("java:S6665")
    public RefDatabase getRefDatabase() {
        IllegalStateException exception = planted.get();
        if (exception != null) {
            throw exception;
        }
        return super.getRefDatabase();
    }
}
