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
/**
 * The local inbox of the messaging: the channel of the type {@code internal}, which keeps the messages of each
 * recipient on a branch of the {@code persons} repository, and the tasks and due notifications computed from the
 * workflows.
 * <p>
 * The module requires {@code de.cuioss.git.document.messaging} transitively, because the inbox is a
 * {@code MessageChannel}, and {@code de.cuioss.git.document.forms} transitively, because the searches take its
 * definitions of kinds and its library index entry; through both it reads {@code de.cuioss.git.document.store}. It
 * requires {@code org.jspecify} statically for the null-safety annotations.
 * <p>
 * The channel is not provided to {@link java.util.ServiceLoader}: it writes through a writer the application opened, so
 * the application passes it to {@code Messaging.open} as an instance.
 */
module de.cuioss.git.document.messaging.inbox {
    exports de.cuioss.git.document.messaging.inbox;

    requires transitive de.cuioss.git.document.messaging;
    requires transitive de.cuioss.git.document.forms;
    requires static org.jspecify;
}
