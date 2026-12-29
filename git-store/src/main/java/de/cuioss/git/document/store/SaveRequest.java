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

import java.util.List;
import java.util.Map;


import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;

/**
 * The input of one explicit save ({@link ExplicitSave}), checked and composed before its first attempt and read by
 * every attempt ({@link SaveAttempt}).
 *
 * @param author   the author
 * @param target   the target branch
 * @param key      the document or entry, which gives the branch a missing target branch starts at
 *                 ({@link StoreReferences#start(DocumentKey)}) and the paths the save may write
 *                 ({@link DocumentPaths#isWritable(DocumentKey, String)})
 * @param draft    the draft reference; {@code null} for a save from the step alone, which reads and settles none
 * @param expected the expected blob id per path
 * @param message  the commit message with its identity trailers
 * @param step     the per-attempt step; {@code null} for none
 * @param updates  the references the save moved, in the clone by its fetches and on the remote by its push, collected
 *                 on the saving thread and emitted after the locks were released
 * @param session  the binaries of the save, whose claims hold the step's handles over all attempts
 */
record SaveRequest(Author author, String target, DocumentKey key, @Nullable String draft, Map<String, ObjectId> expected,
String message, @Nullable SaveStep step, List<StoreEvents.Update> updates, SaveBinaries.Session session) {
}
