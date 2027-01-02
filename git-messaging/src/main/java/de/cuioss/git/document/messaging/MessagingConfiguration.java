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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;


import de.cuioss.git.document.store.StoreOutcome;
import de.cuioss.git.document.store.StoreResult;

/**
 * The typed section {@code messaging} of the configuration, read from the same already-parsed nested map an
 * application hands to {@code StoreConfiguration.from} of {@code git-store}.
 * <ul>
 * <li>{@value #KEY_LINK_TEMPLATE} is required: the template of the link to a document (GDR-MSG-4), read by
 * {@link LinkTemplate}.</li>
 * <li>{@value #KEY_FALLBACK} is optional: the ordered list of the ids of the communication types a recipient without a
 * contact of the requested type falls back along (GDR-MSG-6). It defaults to {@code email}, then {@code internal}; an
 * empty list turns the fallback off. An id occurs once.</li>
 * <li>{@value #KEY_CHANNELS} is optional: a map from the id of a communication type to the id of the channel that
 * delivers it (GDR-MSG-5). A map holds a key once, so a type has at most one channel; several types may name one
 * channel. Absent, no type has a channel.</li>
 * </ul>
 * Every other key of the section is refused, so that a misspelt key does not leave its default in force. Only
 * {@value #KEY_INBOX}, the section of {@code git-messaging-inbox}, is left to that module.
 * <p>
 * Every refusal is {@link StoreOutcome#MALFORMED} with a detail naming the key and the rule, never a configured value
 * (GDR-NFR-3).
 *
 * @param linkTemplate the link template
 * @param fallback     the fallback chain, in its order
 * @param channels     the id of the channel of each mapped type, in configuration order
 */
record MessagingConfiguration(LinkTemplate linkTemplate, List<CommunicationType> fallback,
Map<CommunicationType, String> channels) {

    /** The section of the configuration. */
    static final String SECTION = "messaging";

    /** The key of the link template. */
    static final String KEY_LINK_TEMPLATE = "messaging.link-template";

    /** The key of the fallback chain. */
    static final String KEY_FALLBACK = "messaging.fallback";

    /** The key of the mapping of communication types to channels. */
    static final String KEY_CHANNELS = "messaging.channels";

    /** The key of the section {@code git-messaging-inbox} reads. */
    static final String KEY_INBOX = "messaging.inbox";

    /** The last segments of the keys the section holds. */
    private static final Set<String> KNOWN = Set.of(leaf(KEY_LINK_TEMPLATE), leaf(KEY_FALLBACK), leaf(KEY_CHANNELS),
            leaf(KEY_INBOX));

    /** The form of an unknown key a detail names; another one, as of several lines, is refused unnamed. */
    private static final Pattern NAMED = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    /** The fallback chain of a configuration without {@value #KEY_FALLBACK}. */
    static final List<CommunicationType> DEFAULT_FALLBACK = List.of(CommunicationType.EMAIL,
            CommunicationType.INTERNAL);

    private static final String IS_MISSING = " is missing";
    private static final String IS_MALFORMED = " is malformed";
    private static final String IS_UNKNOWN = " is unknown";
    private static final String UNNAMED_KEY = ": a key";

    /**
     * Copies the fallback chain and the mapping immutably, keeping their order.
     *
     * @param linkTemplate the link template
     * @param fallback     the fallback chain
     * @param channels     the mapping
     */
    MessagingConfiguration {
        Objects.requireNonNull(linkTemplate, "linkTemplate");
        fallback = List.copyOf(fallback);
        channels = Collections.unmodifiableMap(new LinkedHashMap<>(channels));
    }

    /**
     * Reads the section {@value #SECTION} of a configuration.
     *
     * @param configuration the root of the configuration, nested maps keyed by segment
     * @return {@link StoreOutcome#OK} with the section, or {@link StoreOutcome#MALFORMED} naming the key that is
     *         missing, malformed or unknown
     * @throws NullPointerException if {@code configuration} is {@code null}
     */
    static StoreResult<MessagingConfiguration> from(Map<String, ?> configuration) {
        Objects.requireNonNull(configuration, "configuration");
        if (!configuration.containsKey(SECTION)) {
            return malformed(KEY_LINK_TEMPLATE + IS_MISSING);
        }
        if (!(configuration.get(SECTION) instanceof Map<?, ?> section)) {
            return malformed(SECTION + IS_MALFORMED);
        }
        for (Object key : section.keySet()) {
            if (!(key instanceof String text)) {
                return malformed(SECTION + UNNAMED_KEY + IS_UNKNOWN);
            }
            if (!KNOWN.contains(text)) {
                return malformed(SECTION + (NAMED.matcher(text).matches() ? "." + text : UNNAMED_KEY) + IS_UNKNOWN);
            }
        }
        var template = linkTemplate(section);
        if (!template.isOk()) {
            return malformed(Objects.requireNonNull(template.detail()));
        }
        var fallback = fallback(section);
        if (!fallback.isOk()) {
            return malformed(Objects.requireNonNull(fallback.detail()));
        }
        var channels = channels(section);
        if (!channels.isOk()) {
            return malformed(Objects.requireNonNull(channels.detail()));
        }
        return StoreResult.ok(new MessagingConfiguration(Objects.requireNonNull(template.value()),
                Objects.requireNonNull(fallback.value()), Objects.requireNonNull(channels.value())));
    }

    private static StoreResult<LinkTemplate> linkTemplate(Map<?, ?> section) {
        String key = leaf(KEY_LINK_TEMPLATE);
        if (!section.containsKey(key)) {
            return malformed(KEY_LINK_TEMPLATE + IS_MISSING);
        }
        if (!(section.get(key) instanceof String text) || text.isBlank()) {
            return malformed(KEY_LINK_TEMPLATE + IS_MALFORMED);
        }
        return LinkTemplate.of(text.strip());
    }

    private static StoreResult<List<CommunicationType>> fallback(Map<?, ?> section) {
        String key = leaf(KEY_FALLBACK);
        if (!section.containsKey(key)) {
            return StoreResult.ok(DEFAULT_FALLBACK);
        }
        if (!(section.get(key) instanceof List<?> entries)) {
            return malformed(KEY_FALLBACK + IS_MALFORMED);
        }
        List<CommunicationType> chain = new ArrayList<>();
        for (int index = 0; index < entries.size(); index++) {
            if (!(entries.get(index) instanceof String id) || !CommunicationType.ID_FORM.matcher(id).matches()) {
                return malformed(KEY_FALLBACK + "[" + index + "]" + IS_MALFORMED);
            }
            CommunicationType type = CommunicationType.of(id);
            if (chain.contains(type)) {
                return malformed(KEY_FALLBACK + "[" + index + "]: a type named twice");
            }
            chain.add(type);
        }
        return StoreResult.ok(chain);
    }

    private static StoreResult<Map<CommunicationType, String>> channels(Map<?, ?> section) {
        String key = leaf(KEY_CHANNELS);
        Map<CommunicationType, String> mapping = new LinkedHashMap<>();
        if (!section.containsKey(key)) {
            return StoreResult.ok(mapping);
        }
        if (!(section.get(key) instanceof Map<?, ?> entries)) {
            return malformed(KEY_CHANNELS + IS_MALFORMED);
        }
        for (Map.Entry<?, ?> entry : entries.entrySet()) {
            if (!(entry.getKey() instanceof String id) || !CommunicationType.ID_FORM.matcher(id).matches()) {
                return malformed(KEY_CHANNELS + ": a key is no id of a communication type");
            }
            if (!(entry.getValue() instanceof String channel) || channel.isBlank()) {
                return malformed(KEY_CHANNELS + "." + id + IS_MALFORMED);
            }
            mapping.put(CommunicationType.of(id), channel);
        }
        return StoreResult.ok(mapping);
    }

    /** The last segment of a key. */
    private static String leaf(String key) {
        return key.substring(key.lastIndexOf('.') + 1);
    }

    private static <V> StoreResult<V> malformed(String detail) {
        return StoreResult.of(StoreOutcome.MALFORMED, detail);
    }
}
