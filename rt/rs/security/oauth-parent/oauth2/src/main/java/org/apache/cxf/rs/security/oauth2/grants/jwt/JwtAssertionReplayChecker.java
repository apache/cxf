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

package org.apache.cxf.rs.security.oauth2.grants.jwt;

import java.time.Duration;
import java.time.Instant;

import org.apache.cxf.rs.security.jose.jwt.JwtClaims;
import org.apache.cxf.rs.security.oauth2.provider.OAuthServiceException;
import org.apache.cxf.rs.security.oauth2.utils.OAuthConstants;
import org.apache.cxf.rt.security.IdReplayCache;

/**
 * Detects the replay of JWT bearer assertions (RFC 7523), for both the JWT bearer grant and JWT client
 * authentication, in the same way as SAML bearer assertions are checked by the SamlOAuthValidator.
 */
final class JwtAssertionReplayChecker {

    private JwtAssertionReplayChecker() {
    }

    /**
     * Reject the assertion if its "jti" has already been seen for the same issuer. This must be the last
     * check of an assertion, so that only an otherwise valid assertion is cached.
     *
     * @param replayCache the replay cache, or null if replay detection is not enabled
     * @param allowBeyondTTL whether to accept an assertion that is valid for longer than the cache can
     *        hold its identifier
     * @param claims the validated claims of the assertion, which must contain an expiry
     * @param clockOffset the clock offset in seconds that the assertion is still accepted for after its
     *        expiry
     */
    static void checkReplay(IdReplayCache<String> replayCache, boolean allowBeyondTTL,
                            JwtClaims claims, int clockOffset) {
        if (replayCache == null) {
            return;
        }
        // A replay cannot be detected without an identifier, so require one when a cache is configured
        String tokenId = claims.getTokenId();
        if (tokenId == null || tokenId.isEmpty()) {
            throw new OAuthServiceException(OAuthConstants.INVALID_GRANT);
        }

        // The assertion is accepted until its expiry plus the clock offset, so its identifier must be
        // cached at least that long
        Long expiryTime = claims.getExpiryTime();
        Instant expiry = expiryTime != null
            ? Instant.ofEpochSecond(expiryTime).plusSeconds(Math.max(clockOffset, 0)) : null;

        // An assertion that is valid for longer than the cache holds its identifier could be replayed
        // once the identifier has expired from the cache, so reject it
        Duration maxTTL = replayCache.getMaxTTL();
        if (!allowBeyondTTL && maxTTL != null && expiry != null
            && expiry.isAfter(Instant.now().plus(maxTTL))) {
            throw new OAuthServiceException(OAuthConstants.INVALID_GRANT);
        }

        if (!replayCache.putIdIfAbsent(getCacheKey(claims.getIssuer(), tokenId), expiry)) {
            throw new OAuthServiceException(OAuthConstants.INVALID_GRANT);
        }
    }

    /**
     * A "jti" is only unique per issuer (RFC 7519, section 4.1.7), so the cache key is scoped to the
     * issuer. The issuer length is included so that no two (issuer, jti) pairs map to the same key.
     */
    static String getCacheKey(String issuer, String tokenId) {
        String iss = issuer == null ? "" : issuer;
        return "jwt:" + iss.length() + ":" + iss + ":" + tokenId;
    }
}
