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
 * The local inbox and the tasks of the workflows (GDR-INBOX-1 to GDR-INBOX-8).
 * <p>
 * {@link de.cuioss.git.document.messaging.inbox.Inbox} is the channel of the type {@code internal}: a delivery is a
 * signed save of one file on the branch of its recipient, a search returns the messages of a recipient
 * ({@link de.cuioss.git.document.messaging.inbox.InboxQuery}), and the recipient marks a message done. The application
 * runs the retention, the erasure of a person's messages and the carrying of the open messages into a new repository.
 * <p>
 * {@link de.cuioss.git.document.messaging.inbox.WorkflowTasks} finds the documents that wait for a role, and
 * {@link de.cuioss.git.document.messaging.inbox.DueNotifications} the deadlines that became due in a window. Both are
 * computed on every call and stored nowhere.
 * <p>
 * The package schedules nothing and sends nothing on its own.
 */
@NullMarked
package de.cuioss.git.document.messaging.inbox;

import org.jspecify.annotations.NullMarked;
