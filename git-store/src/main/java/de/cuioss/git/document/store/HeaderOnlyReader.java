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


import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;

/**
 * The reader of the walks and reference updates of a hold (GDR-STORE-26): a commit above
 * {@link ExplicitSave#BLOB_LIMIT} is given as the header lines JGit parses, its tree, its parents and its commit time,
 * read as a stream ({@link SignatureVerification#headerOnly}), so none of them loads its body. Every other object is
 * read as the repository holds it.
 * <p>
 * The stream itself keeps a commit stored loose or as a whole object of a pack from being loaded; the delta-base case of
 * {@link SignatureVerification#check} loads it whole here too.
 * <p>
 * Checked against JGit 8.0.0.202612020050-r: {@code ObjectReader.Filter.open(AnyObjectId)} calls the delegate directly,
 * so both {@code open} methods are overridden, and {@code RevWalk} reads a commit through them.
 */
final class HeaderOnlyReader extends ObjectReader.Filter {

    private final ObjectReader reader;
    private final ObjectReader streaming;

    /**
     * Creates the reader.
     *
     * @param repository the repository, read only
     */
    HeaderOnlyReader(Repository repository) {
        reader = repository.newObjectReader();
        // a reader of its own: the threshold must not apply to the trees the hold reads whole
        streaming = repository.newObjectReader();
        streaming.setStreamFileThreshold(Math.min(streaming.getStreamFileThreshold(), ExplicitSave.BLOB_LIMIT + 1));
    }

    @Override
    protected ObjectReader delegate() {
        return reader;
    }

    @Override
    public ObjectLoader open(AnyObjectId id) throws IOException {
        return open(id, ObjectReader.OBJ_ANY);
    }

    @Override
    public ObjectLoader open(AnyObjectId id, int typeHint) throws IOException {
        if ((typeHint == Constants.OBJ_COMMIT || typeHint == ObjectReader.OBJ_ANY)
                && streaming.getObjectSize(id, typeHint) > ExplicitSave.BLOB_LIMIT
                && streaming.open(id, typeHint).getType() == Constants.OBJ_COMMIT) {
            return new ObjectLoader.SmallObject(Constants.OBJ_COMMIT, SignatureVerification.headerOnly(streaming, id));
        }
        return reader.open(id, typeHint);
    }

    @Override
    public void close() {
        streaming.close();
        reader.close();
    }
}
