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

/**
 * A channel {@link java.util.ServiceLoader} finds: it is registered under {@code META-INF/services} of the tests, so
 * {@link Messaging#open(java.util.Map, de.cuioss.git.document.store.PersonDirectory)} loads it. It makes every
 * delivery.
 */
public class LoadedChannel implements MessageChannel {

    /** The id of the channel. */
    static final String ID = "loaded";

    /** Creates the channel, as {@code ServiceLoader} does. */
    public LoadedChannel() {
        // nothing to configure
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public ChannelResult deliver(Delivery delivery) {
        return ChannelResult.delivered();
    }
}
