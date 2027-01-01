/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package org.apache.cxf.rt.security;

import java.io.Closeable;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

/**
 * A cache of token identifiers, used to detect the replay of bearer tokens such as SAML assertions or
 * JWT assertions. It has no dependency beyond the JDK, so that it can be used by any security module;
 * {@code org.apache.cxf.rs.security.common.TokenReplayCache} extends it.
 */
public interface IdReplayCache<T> extends Closeable {

    boolean contains(T id);

    void putId(T id);

    void putId(T id, Instant expiry);

    /**
     * Add the given identifier to the cache if, and only if, it is not already contained in it, as a
     * single atomic operation, so that concurrent requests carrying the same identifier cannot all
     * pass a replay check before any of them has cached it. This default implementation is only
     * atomic with respect to other callers of this method on the same instance; an implementation
     * should override it with the atomic put-if-absent operation of the underlying cache.
     * @param id The identifier to be added
     * @param expiry A custom expiry time for the identifier. Can be null in which case, the default
     *               expiry is used.
     * @return true if the identifier was added, false if it was already contained in the cache or is
     *         null or empty
     */
    default boolean putIdIfAbsent(T id, Instant expiry) {
        if (id == null || "".equals(id)) {
            return false;
        }
        synchronized (this) {
            if (contains(id)) {
                return false;
            }
            putId(id, expiry);
            return true;
        }
    }

    /**
     * Return the maximum time for which this cache holds an identifier. An identifier whose token is
     * valid for longer than this can be replayed once it has expired from the cache, so a replay check
     * should reject such a token. An identifier may still be evicted sooner if the cache is full.
     * @return the maximum time for which this cache holds an identifier, or null if this is not known, or
     *         if the cache does not expire identifiers
     */
    default Duration getMaxTTL() {
        return null;
    }

    void close() throws IOException;
}
