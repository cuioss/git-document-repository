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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import de.cuioss.git.document.core.RepositoryReader;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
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
 * the commit it names, so a draft written anew after a discard is never taken for an applied one. One exception: a
 * restore moves a record onto the restoring commit before it moves the draft ({@link #takeBack}); when the process
 * ends in between, the record names a commit the draft does not hold, whose one parent is the commit the save
 * applied. Such a record counts as naming that parent, so nothing a save published is applied again.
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
     * Tells whether a save applied a draft commit, or a later commit of the draft that has it in its history, without
     * learning whether the remote took its push: the record written before the push is left. Every other save deleted
     * it, so for them the answer is {@code false}.
     *
     * @param repository  the clone of the store
     * @param draftRef    the full name of the draft reference
     * @param draftCommit the full id of the draft commit
     * @return whether a save commit that carries the draft commit may be on the target branch
     * @throws IOException              if the references or a commit cannot be read
     * @throws IllegalArgumentException if {@code draftRef} is no draft reference or {@code draftCommit} no full id
     */
    public static boolean isUnsettled(Repository repository, String draftRef, String draftCommit) throws IOException {
        return !unsettled(repository, draftRef, draftCommit).isEmpty();
    }

    /**
     * The draft commits the unsettled saves of a draft applied that carry a given draft commit: of the records written
     * before a push and left, those whose draft commit is the given one or descends from it. A save reads the draft
     * when it starts, so the commit it applied is the given one, or a later one when the author wrote the draft
     * between the write of that commit and the save.
     *
     * @param repository  the clone of the store
     * @param draftRef    the full name of the draft reference
     * @param draftCommit the full id of a draft commit
     * @return the full ids of the applied draft commits, each once; empty when no unsettled save carries the commit
     * @throws IOException              if the references or a commit cannot be read
     * @throws IllegalArgumentException if {@code draftRef} is no draft reference or {@code draftCommit} no full id
     */
    public static List<String> unsettled(Repository repository, String draftRef, String draftCommit)
            throws IOException {
        ObjectId carried = ObjectId.fromString(draftCommit);
        @Nullable ObjectId draft = tip(repository, draftRef);
        List<String> applied = new ArrayList<>();
        for (ObjectId written : records(repository, draftRef).applying().values()) {
            if (!repository.getObjectDatabase().has(written)) {
                continue;
            }
            @Nullable ObjectId covered = draft == null ? null : covered(repository, draft, written);
            ObjectId recorded = covered == null ? written : covered;
            if (!applied.contains(recorded.name()) && descends(repository, recorded, carried)) {
                applied.add(recorded.name());
            }
        }
        return List.copyOf(applied);
    }

    /**
     * Lets the draft commit that takes back an unsettled one ({@link #isUnsettled}) count as applied in its place. When
     * the save turns out to be published, the changes of the draft count from the commit that takes it back, so the next
     * save does not revert what was published; when it was not, the record counts for nothing and the draft holds no
     * change of the commit taken back. The store moves the records before it moves the draft onto the commit that takes
     * back ({@link StoreWriter#restoreDraft}), so no draft holds a restore that no record covers.
     *
     * @param repository  the clone of the store
     * @param draftRef    the full name of the draft reference
     * @param draftCommit the full id of the unsettled draft commit
     * @param takenBack   the full id of its child, the draft commit that takes back its changes and holds no other one
     * @throws IOException              if a record cannot be read or written
     * @throws IllegalArgumentException if {@code draftRef} is no draft reference or an id no full id
     */
    static void takeBack(Repository repository, String draftRef, String draftCommit, String takenBack)
            throws IOException {
        move(repository, draftRef, ObjectId.fromString(draftCommit), ObjectId.fromString(takenBack), false);
    }

    /**
     * Sets the records {@link #takeBack} moved back to the draft commit they named, after the draft was not moved onto
     * the commit that takes it back.
     *
     * @param repository  the clone of the store
     * @param draftRef    the full name of the draft reference
     * @param draftCommit the full id of the unsettled draft commit
     * @param takenBack   the full id of the commit the records were moved to
     * @throws IOException if a record cannot be read or written
     */
    static void giveBack(Repository repository, String draftRef, String draftCommit, String takenBack)
            throws IOException {
        move(repository, draftRef, ObjectId.fromString(takenBack), ObjectId.fromString(draftCommit), true);
    }

    /**
     * Moves every record of a draft that names one commit to another one, by compare-and-swap. A record an ended
     * restore left on a commit the draft does not hold counts as naming the parent of that commit
     * ({@link #covered}) and is moved with the others.
     */
    private static void move(Repository repository, String draftRef, ObjectId from, ObjectId to, boolean back)
            throws IOException {
        String prefix = StoreReferences.applyingPrefix(draftRef);
        @Nullable ObjectId draft = back ? null : tip(repository, draftRef);
        for (Map.Entry<ObjectId, ObjectId> save : records(repository, draftRef).applying().entrySet()) {
            ObjectId written = save.getValue();
            boolean left = draft != null && !written.equals(from) && repository.getObjectDatabase().has(written)
                    && from.equals(covered(repository, draft, written));
            if (written.equals(from) || left) {
                String name = prefix + save.getKey().name();
                RefUpdate update = repository.updateRef(name);
                update.setExpectedOldObjectId(written);
                update.setNewObjectId(to);
                update.setForceUpdate(back || left);
                update.disableRefLog();
                RefUpdate.Result result = RepositoryReader.update(repository, update);
                boolean moved = result == RefUpdate.Result.FAST_FORWARD || result == RefUpdate.Result.FORCED;
                // a record another save deleted meanwhile needs no change: that save settled the draft
                if (!moved && written.equals(tip(repository, name))) {
                    throw new IOException("a record of a save was not written: " + result);
                }
            }
        }
    }

    /**
     * The draft commit a record counts for: the commit it names when the draft descends from it; the one parent of
     * that commit when the draft descends from the parent only, which is how a restore that ended between its
     * records and its draft leaves a record ({@link #takeBack}); {@code null} when the draft holds neither.
     */
    private static @Nullable ObjectId covered(Repository repository, ObjectId draft, ObjectId recorded)
            throws IOException {
        if (descends(repository, draft, recorded)) {
            return recorded;
        }
        ObjectId parent;
        try (RevWalk walk = RepositoryReader.walk(repository)) {
            RevCommit commit = RepositoryReader.parseCommit(walk, recorded);
            if (commit.getParentCount() != 1) {
                return null;
            }
            parent = commit.getParent(0).copy();
        }
        return descends(repository, draft, parent) ? parent : null;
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
            boolean published = repository.getObjectDatabase().has(save.getKey())
                    && descends(repository, base, save.getKey());
            @Nullable ObjectId applied = published ? covered(repository, draft, save.getValue()) : null;
            if (applied != null && (newest == null || descends(repository, applied, newest))) {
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
