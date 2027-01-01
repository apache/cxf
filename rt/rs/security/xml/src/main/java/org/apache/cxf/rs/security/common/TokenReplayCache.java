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

package org.apache.cxf.rs.security.common;

import org.apache.cxf.rt.security.IdReplayCache;

/**
 * A cache of token identifiers, used to detect the replay of (bearer) tokens such as SAML assertions.
 * <p>
 * The methods are declared by {@link IdReplayCache}, which has no dependency on this module, so that
 * the same cache (for example {@code JCacheTokenReplayCache}) can also be used by modules that do not
 * depend on SAML, such as the JWT bearer handlers of cxf-rt-rs-security-oauth2.
 */
public interface TokenReplayCache<T> extends IdReplayCache<T> {

}
