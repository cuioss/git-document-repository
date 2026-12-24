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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;


import de.cuioss.git.document.core.RepositoryReader;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jspecify.annotations.Nullable;

/**
 * Which draft commit the saves of a draft applied last, read from what they recorded in the clone (GDR-STORE-3): the one
 * rule for the store and for the modules above it that count the changes of a draft themselves.
 * <p>
 * Two records tell it. The applied-draft reference below {@link StoreReferences#APPLIED} names the draft commit a save
 * applied while a newer draft was kept. A reference below {@code refs/applying/}, written before the push under the id of
 * the save commit, names the draft commit that save applies; it counts once the target branch holds the save commit, and
 * stays only when the save could not settle the draft. A record counts for a draft only when the draft descends from
 * the commit it names, so a draft written anew after a discard is never taken for an applied one.
 */
public final class AppliedDrafts {

    private AppliedDrafts() {
        // static functions only
    }

    /**
     * Returns the newest draft commit a save applied, of those the draft descends from. The changes of the draft count
     * from it.
     *
     * @param repository the clone of the store, for example that of {@link StoreWriter#repository()}
     * @param draftRef   the full name of the draft reference ({@link StoreReferences#draft})
     * @param branch     the full name of the target branch of the document, or of the branch a missing one starts at
     * @return the full id of the draft commit; empty when there is no draft or no save applied a commit of it
     * @throws IOException              if the references or a commit cannot be read
     * @throws IllegalArgumentException if {@code draftRef} is no draft reference
     */
    public static Optional<String> newest(Repository repository, String draftRef, String branch) throws IOException {
        Records records = records(repository, draftRef);
        @Nullable ObjectId draft = tip(repository, draftRef);
        return draft == null ? Optional.empty()
                : Optional.ofNullable(newest(repository, draft, tip(repository, branch), records)).map(ObjectId::name);
    }

    /**
     * What the saves of a draft recorded.
     *
     * @param applied  the draft commit the applied-draft reference names; {@code null} for none
     * @param applying the draft commits recorded before a push, by the id of the save commit
     */
    record Records(@Nullable ObjectId applied, Map<ObjectId, ObjectId> applying) {
    }

    /**
     * Reads what the saves of a draft recorded. A reference whose last segment is no full object id was not written by
     * the store and is left out.
     *
     * @param repository the clone
     * @param draftRef   the full name of the draft reference
     * @return the records
     * @throws IOException if the references cannot be read
     */
    static Records records(Repository repository, String draftRef) throws IOException {
        String prefix = StoreReferences.applyingPrefix(draftRef);
        Map<ObjectId, ObjectId> applying = new LinkedHashMap<>();
        for (Ref ref : repository.getRefDatabase().getRefsByPrefix(prefix)) {
            String save = ref.getName().substring(prefix.length());
            @Nullable ObjectId applied = ref.getObjectId();
            if (applied != null && ObjectId.isId(save)) {
                applying.put(ObjectId.fromString(save), applied);
            }
        }
        return new Records(tip(repository, StoreReferences.applied(draftRef)), applying);
    }

    /**
     * The newest draft commit the records name, of those the draft descends from and a save applied. A save commit the
     * clone does not hold was never published.
     *
     * @param repository the clone
     * @param draft      the draft commit
     * @param base       the tip of the target branch, else of the branch it starts at; {@code null} for none
     * @param records    what the saves of the draft recorded
     * @return the draft commit; {@code null} when no save applied a commit of the draft
     * @throws IOException if a commit cannot be read
     */
    static @Nullable ObjectId newest(Repository repository, ObjectId draft, @Nullable ObjectId base, Records records)
            throws IOException {
        @Nullable ObjectId recorded = records.applied();
        @Nullable ObjectId newest = recorded != null && descends(repository, draft, recorded) ? recorded : null;
        if (base == null) {
            return newest;
        }
        for (Map.Entry<ObjectId, ObjectId> save : records.applying().entrySet()) {
            ObjectId applied = save.getValue();
            boolean published = repository.getObjectDatabase().has(save.getKey())
                    && descends(repository, base, save.getKey());
            if (published && descends(repository, draft, applied)
                    && (newest == null || descends(repository, applied, newest))) {
                newest = applied;
            }
        }
        return newest;
    }

    private static @Nullable ObjectId tip(Repository repository, String name) throws IOException {
        @Nullable Ref ref = repository.exactRef(name);
        return ref == null ? null : ref.getObjectId();
    }

    /** Whether a commit descends from, or is, another one. */
    private static boolean descends(Repository repository, ObjectId commit, ObjectId ancestor) throws IOException {
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            return RepositoryReader.isMergedInto(walk, RepositoryReader.parseCommit(walk, ancestor),
                    RepositoryReader.parseCommit(walk, commit));
        }
    }
}
