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

import java.util.List;
import java.util.Set;

import org.apache.cxf.jaxrs.utils.JAXRSUtils;
import org.apache.cxf.rs.security.jose.jws.JwsHeaders;
import org.apache.cxf.rs.security.jose.jws.JwsSignatureVerifier;
import org.apache.cxf.rs.security.jose.jws.JwsUtils;
import org.apache.cxf.rs.security.jose.jwt.JwtClaims;
import org.apache.cxf.rs.security.jose.jwt.JwtConstants;
import org.apache.cxf.rs.security.jose.jwt.JwtUtils;
import org.apache.cxf.rs.security.oauth2.common.Client;
import org.apache.cxf.rs.security.oauth2.grants.AbstractGrantHandler;
import org.apache.cxf.rs.security.oauth2.provider.OAuthServiceException;
import org.apache.cxf.rs.security.oauth2.utils.OAuthConstants;
import org.apache.cxf.rt.security.IdReplayCache;


/**
 * The "JWT Bearer" grant handler
 */
public abstract class AbstractJwtHandler extends AbstractGrantHandler {

    private Set<String> supportedIssuers;
    private JwsSignatureVerifier jwsVerifier;
    private int ttl;
    private int clockOffset;
    private String audience;
    private IdReplayCache<String> replayCache;
    private boolean allowAssertionsBeyondReplayCacheTTL;

    protected AbstractJwtHandler(List<String> grants) {
        super(grants);
    }

    protected void validateSignature(JwsHeaders headers, String unsignedText, byte[] signature) {
        JwsSignatureVerifier theSigVerifier = getInitializedSigVerifier(headers);
        if (!theSigVerifier.verify(headers, unsignedText, signature)) {
            throw new OAuthServiceException(OAuthConstants.INVALID_GRANT);
        }
    }

    protected void validateClaims(Client client, JwtClaims claims) {
        if (getAudience() != null) {
            JAXRSUtils.getCurrentMessage().put(JwtConstants.EXPECTED_CLAIM_AUDIENCE, getAudience());
        }
        // We must have an Audience (RFC 7523, section 3)
        JwtUtils.validateTokenClaims(claims, ttl, clockOffset, true, true);

        validateIssuer(claims.getIssuer());
        validateSubject(client, claims.getSubject());

        // We must have an Expiry
        if (claims.getClaim(JwtConstants.CLAIM_EXPIRY) == null) {
            throw new OAuthServiceException(OAuthConstants.INVALID_GRANT);
        }

        // This must be the last check, so that only an otherwise valid assertion is cached
        JwtAssertionReplayChecker.checkReplay(replayCache, allowAssertionsBeyondReplayCacheTTL, claims,
                                              clockOffset);
    }

    protected void validateIssuer(String issuer) {
        if (issuer == null || (supportedIssuers != null && !supportedIssuers.contains(issuer))) {
            throw new OAuthServiceException(OAuthConstants.INVALID_GRANT);
        }
    }

    protected void validateSubject(Client client, String subject) {
        // We must have a Subject
        if (subject == null) {
            throw new OAuthServiceException(OAuthConstants.INVALID_GRANT);
        }
        // Strict-by-default: require the assertion subject to match the authenticated client id.
        // Subclasses can override this method to support a different authorization model
        // (for example, trusted delegation with an explicit client-to-subject policy).
        if (client != null && client.getClientId() != null
            && !client.getClientId().equals(subject)) {
            throw new OAuthServiceException(OAuthConstants.INVALID_GRANT);
        }
    }
    public void setSupportedIssuers(Set<String> supportedIssuers) {
        this.supportedIssuers = supportedIssuers;
    }

    public void setJwsVerifier(JwsSignatureVerifier jwsVerifier) {
        this.jwsVerifier = jwsVerifier;
    }
    protected JwsSignatureVerifier getInitializedSigVerifier(JwsHeaders headers) {
        if (jwsVerifier != null) {
            return jwsVerifier;
        }
        return JwsUtils.loadSignatureVerifier(headers, true);
    }

    public int getTtl() {
        return ttl;
    }

    public void setTtl(int ttl) {
        this.ttl = ttl;
    }

    public int getClockOffset() {
        return clockOffset;
    }

    public void setClockOffset(int clockOffset) {
        this.clockOffset = clockOffset;
    }

    public String getAudience() {
        return audience;
    }

    public void setAudience(String audience) {
        this.audience = audience;
    }

    /**
     * Set the cache used to detect the replay of JWT bearer assertions. If it is set, an assertion must
     * have a "jti" claim, and is rejected if the same issuer and "jti" have already been seen, until the
     * assertion expires. It is not set by default. A TokenReplayCache, such as the JCacheTokenReplayCache
     * of cxf-rt-rs-security-xml, can be used.
     * @param replayCache the replay cache
     */
    public void setReplayCache(IdReplayCache<String> replayCache) {
        this.replayCache = replayCache;
    }

    public IdReplayCache<String> getReplayCache() {
        return replayCache;
    }

    /**
     * Whether to accept an assertion that is valid for longer than the replay cache can hold its "jti"
     * (see IdReplayCache#getMaxTTL()). Such an assertion can be replayed once its "jti" has expired from
     * the cache, so it is rejected by default.
     * @param allowAssertionsBeyondReplayCacheTTL whether to accept such assertions
     */
    public void setAllowAssertionsBeyondReplayCacheTTL(boolean allowAssertionsBeyondReplayCacheTTL) {
        this.allowAssertionsBeyondReplayCacheTTL = allowAssertionsBeyondReplayCacheTTL;
    }

    public boolean isAllowAssertionsBeyondReplayCacheTTL() {
        return allowAssertionsBeyondReplayCacheTTL;
    }
}
