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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import de.cuioss.git.document.core.GitTreeEdit;

/**
 * The binaries of the per-attempt steps of the saves of one clone (GDR-STORE-27), over its {@link Uploads}: a save
 * opens a {@link Session}, whose claims hold the handles of its steps' binaries over all attempts, resolves the edits
 * and binaries of each attempt's step into puts by blob id, and consumes the resolved uploads once the save is saved.
 * A save whose push ended as the passed-on {@code FAILED} or {@code UNREACHABLE} may have been published
 * unacknowledged: it retires the
 * resolved uploads instead, which keeps their references and refuses their handles. Nothing here writes a commit or
 * moves a branch.
 */
final class SaveBinaries {

    private final Uploads uploads;

    /**
     * Creates the binaries of the saves of a clone.
     *
     * @param uploads the uploads of the clone
     * @throws NullPointerException if {@code uploads} is {@code null}
     */
    SaveBinaries(Uploads uploads) {
        this.uploads = Objects.requireNonNull(uploads, "uploads");
    }

    /**
     * Opens the binaries of one save; the caller closes the session once the save ended, which releases the handles it
     * holds.
     *
     * @return the session of the save
     */
    Session open() {
        return new Session(uploads.claims());
    }

    /**
     * A step's edits with its binaries as puts by blob id, and the uploads they consume.
     *
     * @param edits    the step's edits followed by a put by blob id per binary
     * @param consumed the uploads the binaries consume
     */
    record Puts(List<GitTreeEdit> edits, List<Uploads.Consumed> consumed) {

        /** The puts of a save without a step's binaries: no edits, nothing consumed. */
        static final Puts NONE = new Puts(List.of(), List.of());

        /**
         * Creates the puts.
         *
         * @param edits    the edits
         * @param consumed the consumed uploads
         * @throws NullPointerException if an argument is {@code null}
         */
        Puts {
            edits = List.copyOf(edits);
            consumed = List.copyOf(consumed);
        }
    }

    /**
     * The binaries of one save: the claims of its handles, held from the first attempt until the save ended.
     */
    final class Session implements AutoCloseable {

        private final Uploads.Claims claims;

        private Session(Uploads.Claims claims) {
            this.claims = claims;
        }

        /**
         * Resolves the edits of a step with its binaries: a put by blob id among its edits is
         * {@link StoreOutcome#MALFORMED} ({@value Uploads#RAW_BLOB}), and so is a path both an edit and a binary name
         * ({@value Uploads#PATH_TWICE}), which the save's merge of the edits would otherwise reduce to the binary; every
         * binary becomes a put by the id of its upload after the issuer check ({@link Uploads#resolve}). Nothing is
         * written.
         *
         * @param edits    the step's edits
         * @param binaries the step's binaries per path
         * @return {@link StoreOutcome#OK} with the step's edits followed by the puts of its binaries, or the refusal
         */
        StoreResult<Puts> resolve(List<GitTreeEdit> edits, Map<String, BinaryRef> binaries) {
            if (Uploads.holdsRawBlob(edits)) {
                return StoreResult.of(StoreOutcome.MALFORMED, Uploads.RAW_BLOB);
            }
            if (edits.stream().map(GitTreeEdit::path).anyMatch(binaries::containsKey)) {
                return StoreResult.of(StoreOutcome.MALFORMED, Uploads.PATH_TWICE);
            }
            var resolved = uploads.resolve(binaries, claims);
            if (!resolved.isOk()) {
                return new StoreResult<>(resolved.outcome(), null, resolved.detail());
            }
            Uploads.Resolved puts = Objects.requireNonNull(resolved.value());
            List<GitTreeEdit> all = new ArrayList<>(edits);
            all.addAll(puts.puts());
            return StoreResult.ok(new Puts(all, puts.consumed()));
        }

        /**
         * Consumes the uploads of resolved puts once the save is saved ({@link Uploads#delete}); the claims still hold
         * the handles, so the consumption is recorded before they are released.
         *
         * @param puts the puts whose uploads are consumed
         */
        void consume(Puts puts) {
            uploads.delete(puts.consumed());
        }

        /**
         * Retires the uploads of resolved puts after a push that may have been published without an acknowledgment
         * ({@link Uploads#retire}): their handles are refused by every later save or draft of this writer, and their
         * references stay for the draft expiry. The claims still hold the handles, so the retirement is recorded before
         * they are released.
         *
         * @param puts the puts whose uploads are retired
         */
        void retire(Puts puts) {
            uploads.retire(puts.consumed());
        }

        /** Releases the handles the session holds. */
        @Override
        public void close() {
            claims.close();
        }
    }
}
