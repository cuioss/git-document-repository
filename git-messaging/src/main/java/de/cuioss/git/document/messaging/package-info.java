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
 * Messaging over the store (GDR-MSG-1 to GDR-MSG-8): the body of a message
 * ({@link de.cuioss.git.document.messaging.MessageBody}), the communication types
 * ({@link de.cuioss.git.document.messaging.CommunicationType}), the call that sends a body to recipients over types
 * ({@link de.cuioss.git.document.messaging.Messaging}), the channel SPI an application implements
 * ({@link de.cuioss.git.document.messaging.MessageChannel}), the outcomes
 * ({@link de.cuioss.git.document.messaging.MessagingOutcome}) and the log messages of {@code git-messaging}
 * ({@link de.cuioss.git.document.messaging.GitMessagingLogMessages}).
 * <p>
 * The package delivers nothing itself: every delivery goes through a channel of the application, the local inbox
 * included. It neither retries nor schedules.
 */
@NullMarked
package de.cuioss.git.document.messaging;

import org.jspecify.annotations.NullMarked;
