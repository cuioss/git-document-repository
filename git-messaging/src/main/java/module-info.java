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
 * Messaging over the store: the model of a message, the call that sends it, the channel SPI and the mapping of
 * communication types to channels.
 * <p>
 * The module requires {@code de.cuioss.git.document.store} transitively, because its public API takes the store's
 * {@code Caller}, {@code Attestation}, {@code PersonDirectory} and {@code TypedLink} and passes the store's outcomes
 * on; through it the module also reads {@code de.cuioss.java.tools}, whose {@code LogRecord} the public holder
 * {@code GitMessagingLogMessages} exposes. It requires {@code org.jspecify} statically for the null-safety
 * annotations.
 * <p>
 * It uses the channel SPI {@code MessageChannel}: {@code Messaging.open} finds the channels of an application through
 * {@link java.util.ServiceLoader}, or takes them as instances. The module provides no channel itself.
 */
module de.cuioss.git.document.messaging {
    exports de.cuioss.git.document.messaging;

    requires transitive de.cuioss.git.document.store;
    requires static org.jspecify;

    uses de.cuioss.git.document.messaging.MessageChannel;
}
