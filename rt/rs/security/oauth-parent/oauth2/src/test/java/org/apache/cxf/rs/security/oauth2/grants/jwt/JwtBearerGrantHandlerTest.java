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

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import jakarta.ws.rs.core.MultivaluedMap;
import org.apache.cxf.jaxrs.impl.MetadataMap;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.apache.cxf.rs.security.jose.jwa.SignatureAlgorithm;
import org.apache.cxf.rs.security.jose.jws.HmacJwsSignatureProvider;
import org.apache.cxf.rs.security.jose.jws.HmacJwsSignatureVerifier;
import org.apache.cxf.rs.security.jose.jws.JwsJwtCompactProducer;
import org.apache.cxf.rs.security.jose.jwt.JwtClaims;
import org.apache.cxf.rs.security.oauth2.common.AccessTokenRegistration;
import org.apache.cxf.rs.security.oauth2.common.Client;
import org.apache.cxf.rs.security.oauth2.common.ServerAccessToken;
import org.apache.cxf.rs.security.oauth2.grants.OAuthDataProviderImpl;
import org.apache.cxf.rs.security.oauth2.provider.OAuthServiceException;
import org.apache.cxf.rs.security.oauth2.tokens.bearer.BearerAccessToken;
import org.apache.cxf.rt.security.IdReplayCache;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class JwtBearerGrantHandlerTest {

    private static final String SIGNING_KEY = "jwt-grant-test-signing-key";
    private static final String AUDIENCE = "https://localhost:8080/oauth2/token";

    @Before
    public void setUp() throws Exception {
        setThreadLocalMessage(new MessageImpl());
    }

    @After
    public void tearDown() throws Exception {
        setThreadLocalMessage(null);
    }

    @Test
    public void testMismatchedClientAndSubjectRejected() {
        JwtBearerGrantHandler handler = new JwtBearerGrantHandler();
        handler.setDataProvider(new SubjectAwareDataProvider());
        handler.setJwsVerifier(new HmacJwsSignatureVerifier(SIGNING_KEY, SignatureAlgorithm.HS256));
        handler.setAudience(AUDIENCE);

        Client client = new Client("fuzz-client", "secret", true);
        String assertion = createSignedAssertion("trusted-issuer", "victim-user", AUDIENCE);

        MultivaluedMap<String, String> params = new MetadataMap<>();
        params.putSingle(Constants.CLIENT_GRANT_ASSERTION_PARAM, assertion);

        try {
            handler.createAccessToken(client, params);
            fail("OAuthServiceException expected");
        } catch (OAuthServiceException expected) {
            assertEquals("invalid_grant", expected.getMessage());
        }
    }

    @Test
    public void testMatchingClientAndSubjectAccepted() {
        JwtBearerGrantHandler handler = new JwtBearerGrantHandler();
        handler.setDataProvider(new SubjectAwareDataProvider());
        handler.setJwsVerifier(new HmacJwsSignatureVerifier(SIGNING_KEY, SignatureAlgorithm.HS256));
        handler.setAudience(AUDIENCE);

        Client client = new Client("fuzz-client", "secret", true);
        String assertion = createSignedAssertion("trusted-issuer", client.getClientId(), AUDIENCE);

        MultivaluedMap<String, String> params = new MetadataMap<>();
        params.putSingle(Constants.CLIENT_GRANT_ASSERTION_PARAM, assertion);

        ServerAccessToken token = handler.createAccessToken(client, params);

        assertNotNull(token);
        assertNotNull(token.getSubject());
        assertEquals(client.getClientId(), token.getSubject().getLogin());
    }

    @Test
    public void testMissingAudienceRejected() {
        JwtBearerGrantHandler handler = new JwtBearerGrantHandler();
        handler.setDataProvider(new SubjectAwareDataProvider());
        handler.setJwsVerifier(new HmacJwsSignatureVerifier(SIGNING_KEY, SignatureAlgorithm.HS256));

        Client client = new Client("fuzz-client", "secret", true);
        String assertion = createSignedAssertion("trusted-issuer", client.getClientId(), null);

        MultivaluedMap<String, String> params = new MetadataMap<>();
        params.putSingle(Constants.CLIENT_GRANT_ASSERTION_PARAM, assertion);

        try {
            handler.createAccessToken(client, params);
            fail("OAuthServiceException expected");
        } catch (OAuthServiceException expected) {
            assertEquals("invalid_grant", expected.getMessage());
        }
    }

    @Test
    public void testReplayedAssertionRejectedWithReplayCache() {
        JwtBearerGrantHandler handler = createHandler();
        handler.setReplayCache(new InMemoryReplayCache(null));

        Client client = new Client("fuzz-client", "secret", true);
        String assertion = createSignedAssertion("trusted-issuer", client.getClientId(), AUDIENCE, "jti-1", 300);

        assertNotNull(handler.createAccessToken(client, assertionParams(assertion)));
        assertInvalidGrant(handler, client, assertion);
    }

    @Test
    public void testReplayedAssertionAcceptedWithoutReplayCache() {
        // Replay detection is opt-in, as for SAML bearer assertions
        JwtBearerGrantHandler handler = createHandler();

        Client client = new Client("fuzz-client", "secret", true);
        String assertion = createSignedAssertion("trusted-issuer", client.getClientId(), AUDIENCE, "jti-1", 300);

        assertNotNull(handler.createAccessToken(client, assertionParams(assertion)));
        assertNotNull(handler.createAccessToken(client, assertionParams(assertion)));
    }

    @Test
    public void testAssertionWithoutJtiRejectedWithReplayCache() {
        JwtBearerGrantHandler handler = createHandler();
        InMemoryReplayCache cache = new InMemoryReplayCache(null);
        handler.setReplayCache(cache);

        Client client = new Client("fuzz-client", "secret", true);
        String assertion = createSignedAssertion("trusted-issuer", client.getClientId(), AUDIENCE, null, 300);

        assertInvalidGrant(handler, client, assertion);
        assertTrue(cache.ids.isEmpty());
    }

    @Test
    public void testSameJtiFromDifferentIssuersAccepted() {
        JwtBearerGrantHandler handler = createHandler();
        handler.setReplayCache(new InMemoryReplayCache(null));

        Client client = new Client("fuzz-client", "secret", true);
        assertNotNull(handler.createAccessToken(client, assertionParams(
            createSignedAssertion("issuer-a", client.getClientId(), AUDIENCE, "shared-jti", 300))));
        assertNotNull(handler.createAccessToken(client, assertionParams(
            createSignedAssertion("issuer-b", client.getClientId(), AUDIENCE, "shared-jti", 300))));
    }

    @Test
    public void testInvalidAssertionIsNotCached() {
        JwtBearerGrantHandler handler = createHandler();
        InMemoryReplayCache cache = new InMemoryReplayCache(null);
        handler.setReplayCache(cache);

        Client client = new Client("fuzz-client", "secret", true);
        // the subject does not match the client, so the assertion is rejected before the replay check
        assertInvalidGrant(handler, client,
                           createSignedAssertion("trusted-issuer", "victim-user", AUDIENCE, "jti-1", 300));
        assertTrue(cache.ids.isEmpty());

        assertNotNull(handler.createAccessToken(client, assertionParams(
            createSignedAssertion("trusted-issuer", client.getClientId(), AUDIENCE, "jti-1", 300))));
    }

    @Test
    public void testAssertionOutlivingReplayCacheRejected() {
        JwtBearerGrantHandler handler = createHandler();
        handler.setReplayCache(new InMemoryReplayCache(Duration.ofSeconds(60)));

        Client client = new Client("fuzz-client", "secret", true);
        assertInvalidGrant(handler, client,
                           createSignedAssertion("trusted-issuer", client.getClientId(), AUDIENCE, "jti-1", 3600));

        handler.setAllowAssertionsBeyondReplayCacheTTL(true);
        assertNotNull(handler.createAccessToken(client, assertionParams(
            createSignedAssertion("trusted-issuer", client.getClientId(), AUDIENCE, "jti-2", 3600))));
    }

    @Test
    public void testReplayCacheExpiryCoversClockOffset() {
        JwtBearerGrantHandler handler = createHandler();
        handler.setClockOffset(120);
        InMemoryReplayCache cache = new InMemoryReplayCache(null);
        handler.setReplayCache(cache);

        Client client = new Client("fuzz-client", "secret", true);
        long now = System.currentTimeMillis() / 1000;
        assertNotNull(handler.createAccessToken(client, assertionParams(
            createSignedAssertion("trusted-issuer", client.getClientId(), AUDIENCE, "jti-1", 300))));

        Instant expiry = cache.ids.get(JwtAssertionReplayChecker.getCacheKey("trusted-issuer", "jti-1"));
        assertNotNull(expiry);
        assertTrue(expiry.getEpochSecond() >= now + 300 + 120);
    }

    @Test
    public void testCacheKeyIsScopedToIssuer() {
        assertNotEquals(JwtAssertionReplayChecker.getCacheKey("a:b", "c"),
                        JwtAssertionReplayChecker.getCacheKey("a", "b:c"));
        assertEquals(JwtAssertionReplayChecker.getCacheKey("iss", "id"),
                     JwtAssertionReplayChecker.getCacheKey("iss", "id"));
    }

    private static JwtBearerGrantHandler createHandler() {
        JwtBearerGrantHandler handler = new JwtBearerGrantHandler();
        handler.setDataProvider(new SubjectAwareDataProvider());
        handler.setJwsVerifier(new HmacJwsSignatureVerifier(SIGNING_KEY, SignatureAlgorithm.HS256));
        handler.setAudience(AUDIENCE);
        return handler;
    }

    private static MultivaluedMap<String, String> assertionParams(String assertion) {
        MultivaluedMap<String, String> params = new MetadataMap<>();
        params.putSingle(Constants.CLIENT_GRANT_ASSERTION_PARAM, assertion);
        return params;
    }

    private static void assertInvalidGrant(JwtBearerGrantHandler handler, Client client, String assertion) {
        try {
            handler.createAccessToken(client, assertionParams(assertion));
            fail("OAuthServiceException expected");
        } catch (OAuthServiceException expected) {
            assertEquals("invalid_grant", expected.getMessage());
        }
    }

    private static String createSignedAssertion(String issuer, String subject, String audience,
                                                String tokenId, long lifetimeSeconds) {
        long now = System.currentTimeMillis() / 1000;
        JwtClaims claims = new JwtClaims();
        claims.setIssuer(issuer);
        claims.setSubject(subject);
        claims.setIssuedAt(now);
        claims.setExpiryTime(now + lifetimeSeconds);
        claims.setAudience(audience);
        if (tokenId != null) {
            claims.setTokenId(tokenId);
        }

        JwsJwtCompactProducer producer = new JwsJwtCompactProducer(claims);
        return producer.signWith(new HmacJwsSignatureProvider(SIGNING_KEY, SignatureAlgorithm.HS256));
    }

    private static final class InMemoryReplayCache implements IdReplayCache<String> {
        private final Map<String, Instant> ids = new HashMap<>();
        private final Duration maxTTL;

        InMemoryReplayCache(Duration maxTTL) {
            this.maxTTL = maxTTL;
        }

        @Override
        public boolean contains(String id) {
            return ids.containsKey(id);
        }

        @Override
        public void putId(String id) {
            putId(id, null);
        }

        @Override
        public void putId(String id, Instant expiry) {
            ids.put(id, expiry);
        }

        @Override
        public Duration getMaxTTL() {
            return maxTTL;
        }

        @Override
        public void close() {
        }
    }

    private static String createSignedAssertion(String issuer, String subject, String audience) {
        long now = System.currentTimeMillis() / 1000;
        JwtClaims claims = new JwtClaims();
        claims.setIssuer(issuer);
        claims.setSubject(subject);
        claims.setIssuedAt(now);
        claims.setExpiryTime(now + 300);
        if (audience != null) {
            claims.setAudience(audience);
        }

        JwsJwtCompactProducer producer = new JwsJwtCompactProducer(claims);
        return producer.signWith(new HmacJwsSignatureProvider(SIGNING_KEY, SignatureAlgorithm.HS256));
    }

    private static final class SubjectAwareDataProvider extends OAuthDataProviderImpl {
        @Override
        public ServerAccessToken createAccessToken(AccessTokenRegistration accessToken) {
            BearerAccessToken token = new BearerAccessToken(accessToken.getClient(), 3600);
            token.setSubject(accessToken.getSubject());
            token.setGrantType(accessToken.getGrantType());
            return token;
        }
    }

    private static void setThreadLocalMessage(Message message) throws Exception {
        Field f = PhaseInterceptorChain.class.getDeclaredField("CURRENT_MESSAGE");
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        ThreadLocal<Message> tl = (ThreadLocal<Message>) f.get(null);
        if (message == null) {
            tl.remove();
        } else {
            tl.set(message);
        }
    }
}