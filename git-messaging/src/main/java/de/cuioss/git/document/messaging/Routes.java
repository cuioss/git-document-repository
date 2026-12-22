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
package de.cuioss.git.document.messaging;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The routes of an opened messaging (GDR-MSG-5, GDR-MSG-6): the channel {@code messaging.channels} maps each
 * communication type to, and the fallback chain of {@code messaging.fallback}.
 *
 * @param channels the channel of each mapped type
 * @param fallback the fallback chain, in its order; empty when the fallback is off
 */
record Routes(Map<CommunicationType, MessageChannel> channels, List<CommunicationType> fallback) {

    /**
     * Copies both components immutably.
     *
     * @param channels the channel of each mapped type
     * @param fallback the fallback chain
     */
    Routes {
        channels = Collections.unmodifiableMap(new LinkedHashMap<>(channels));
        fallback = List.copyOf(fallback);
    }

    /**
     * Returns the channel of a type.
     *
     * @param type the type
     * @return the channel, or empty for a type the mapping does not name
     */
    Optional<MessageChannel> channel(CommunicationType type) {
        return Optional.ofNullable(channels.get(type));
    }
}
