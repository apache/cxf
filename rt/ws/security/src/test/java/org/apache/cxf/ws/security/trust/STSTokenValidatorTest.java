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
package org.apache.cxf.ws.security.trust;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import org.apache.cxf.helpers.DOMUtils;
import org.apache.cxf.message.Message;
import org.apache.cxf.ws.security.wss4j.saml.SAML2CallbackHandler;
import org.apache.wss4j.common.cache.MemoryReplayCache;
import org.apache.wss4j.common.cache.ReplayCache;
import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.CryptoFactory;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.common.saml.SAMLCallback;
import org.apache.wss4j.common.saml.SAMLUtil;
import org.apache.wss4j.common.saml.SamlAssertionWrapper;
import org.apache.wss4j.common.saml.bean.ConditionsBean;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.saml.WSSSAMLKeyInfoProcessor;
import org.apache.wss4j.dom.validate.Credential;

import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Tests for local validation of SAML Assertions in the STSTokenValidator.
 */
public class STSTokenValidatorTest {

    private static final String STS_REJECTED = "rejected by the STS";

    private static Crypto signingCrypto;
    private static Crypto trustedCrypto;
    private static Crypto untrustedCrypto;

    @BeforeClass
    public static void init() throws Exception {
        WSSConfig.init();
        signingCrypto = CryptoFactory.getInstance("outsecurity.properties");
        // Contains the signing certificate
        trustedCrypto = CryptoFactory.getInstance("outsecurity.properties");
        // Only trusts an unrelated CA
        untrustedCrypto = CryptoFactory.getInstance("cxfca.properties");
    }

    @Test
    public void testTrustedSignedAssertion() throws Exception {
        STSTokenValidator validator = new STSTokenValidator();
        RequestData data = createRequestData(trustedCrypto);
        assertTrue(validator.isValidatedLocally(createCredential(true, data), data));
    }

    @Test
    public void testUntrustedSignedAssertion() throws Exception {
        STSTokenValidator validator = new STSTokenValidator();
        RequestData data = createRequestData(untrustedCrypto);
        assertFalse(validator.isValidatedLocally(createCredential(true, data), data));
    }

    /**
     * An unsigned Assertion must not be treated as validated locally because a previous
     * signed Assertion was trusted.
     */
    @Test
    public void testUnsignedAssertionAfterTrustedAssertion() throws Exception {
        STSTokenValidator validator = new STSTokenValidator();

        RequestData trustedData = createRequestData(trustedCrypto);
        assertTrue(validator.isValidatedLocally(createCredential(true, trustedData), trustedData));

        RequestData data = createRequestData(trustedCrypto);
        assertFalse(validator.isValidatedLocally(createCredential(false, data), data));
    }

    /**
     * An untrusted Assertion must never be treated as validated locally, even when a trusted
     * Assertion is validated concurrently by the same STSTokenValidator.
     */
    @Test
    public void testConcurrentTrustedAndUntrustedAssertions() throws Exception {
        final STSTokenValidator validator = new STSTokenValidator();
        final int iterations = 200;

        final RequestData trustedData = createRequestData(trustedCrypto);
        final Credential trustedCredential = createCredential(true, trustedData);
        final RequestData untrustedData = createRequestData(untrustedCrypto);
        final Credential untrustedCredential = createCredential(true, untrustedData);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> trusted = () -> {
                boolean result = true;
                for (int i = 0; i < iterations; i++) {
                    result &= validator.isValidatedLocally(trustedCredential, trustedData);
                }
                return result;
            };
            Callable<Boolean> untrusted = () -> {
                boolean result = false;
                for (int i = 0; i < iterations; i++) {
                    result |= validator.isValidatedLocally(untrustedCredential, untrustedData);
                }
                return result;
            };

            Future<Boolean> trustedResult = executor.submit(trusted);
            Future<Boolean> untrustedResult = executor.submit(untrusted);

            assertTrue(trustedResult.get(60, TimeUnit.SECONDS));
            assertFalse(untrustedResult.get(60, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * The OneTimeUse ID of an Assertion that is trusted locally is cached, so it can not be replayed.
     */
    @Test
    public void testOneTimeUseLocallyTrustedAssertion() throws Exception {
        STSTokenValidator validator = new StubSTSTokenValidator(false, false);
        RequestData data = createRequestData(trustedCrypto, new MemoryReplayCache());
        Credential credential = createCredential(true, data, "_" + UUID.randomUUID());

        validator.validate(credential, data);
        assertReplayRejected(validator, credential, data);
        data.getSamlOneTimeUseReplayCache().close();
    }

    /**
     * An Assertion whose signature is not trusted locally is passed on to the STS. Its OneTimeUse ID must not
     * be cached if the STS rejects it: otherwise an attacker could send an Assertion signed with an untrusted
     * key that carries the ID of a genuine one, so that the genuine Assertion is then rejected as a replay.
     */
    @Test
    public void testOneTimeUseNotCachedWhenSTSRejects() throws Exception {
        ReplayCache replayCache = new MemoryReplayCache();
        String id = "_" + UUID.randomUUID();

        RequestData untrustedData = createRequestData(untrustedCrypto, replayCache);
        try {
            new StubSTSTokenValidator(false, false).validate(createCredential(true, untrustedData, id),
                                                             untrustedData);
            fail("Expected the STS to reject the Assertion");
        } catch (WSSecurityException ex) {
            assertEquals(STS_REJECTED, ex.getMessage());
        }

        // The genuine Assertion is accepted, and is cached so that it can not be replayed
        STSTokenValidator validator = new StubSTSTokenValidator(false, false);
        RequestData trustedData = createRequestData(trustedCrypto, replayCache);
        Credential credential = createCredential(true, trustedData, id);
        validator.validate(credential, trustedData);
        assertReplayRejected(validator, credential, trustedData);
        replayCache.close();
    }

    /**
     * The OneTimeUse ID of an Assertion that is not trusted locally is cached once the STS has validated it.
     */
    @Test
    public void testOneTimeUseCachedWhenSTSValidates() throws Exception {
        STSTokenValidator validator = new StubSTSTokenValidator(false, true);
        RequestData data = createRequestData(untrustedCrypto, new MemoryReplayCache());
        Credential credential = createCredential(true, data, "_" + UUID.randomUUID());

        validator.validate(credential, data);
        assertReplayRejected(validator, credential, data);
        data.getSamlOneTimeUseReplayCache().close();
    }

    /**
     * With alwaysValidateToSts, the OneTimeUse ID is cached once the STS has validated the Assertion, and not
     * if the STS rejects it.
     */
    @Test
    public void testOneTimeUseAlwaysValidateToSts() throws Exception {
        ReplayCache replayCache = new MemoryReplayCache();
        RequestData data = createRequestData(trustedCrypto, replayCache);
        Credential credential = createCredential(true, data, "_" + UUID.randomUUID());

        try {
            new StubSTSTokenValidator(true, false).validate(credential, data);
            fail("Expected the STS to reject the Assertion");
        } catch (WSSecurityException ex) {
            assertEquals(STS_REJECTED, ex.getMessage());
        }

        STSTokenValidator validator = new StubSTSTokenValidator(true, true);
        validator.validate(credential, data);
        assertReplayRejected(validator, credential, data);
        replayCache.close();
    }

    private static void assertReplayRejected(STSTokenValidator validator, Credential credential, RequestData data)
        throws Exception {
        try {
            validator.validate(credential, data);
            fail("Expected failure on a replayed OneTimeUse Assertion");
        } catch (WSSecurityException ex) {
            assertEquals(WSSecurityException.ErrorCode.INVALID_SECURITY, ex.getErrorCode());
        }
    }

    private static RequestData createRequestData(Crypto sigVerCrypto, ReplayCache replayCache) {
        RequestData data = createRequestData(sigVerCrypto);
        data.setSamlOneTimeUseReplayCache(replayCache);
        return data;
    }

    private static RequestData createRequestData(Crypto sigVerCrypto) {
        RequestData data = new RequestData();
        data.setSigVerCrypto(sigVerCrypto);
        data.setWssConfig(WSSConfig.getNewInstance());
        return data;
    }

    private static Credential createCredential(boolean signed, RequestData data) throws Exception {
        return createCredential(signed, data, null);
    }

    /**
     * Create a Credential holding an Assertion, a OneTimeUse Assertion with the given ID if it is not null
     */
    private static Credential createCredential(boolean signed, RequestData data, String oneTimeUseId)
        throws Exception {
        SAML2CallbackHandler callbackHandler = new SAML2CallbackHandler();
        SAMLCallback samlCallback = new SAMLCallback();
        SAMLUtil.doSAMLCallback(callbackHandler, samlCallback);
        if (oneTimeUseId != null) {
            ConditionsBean conditions = new ConditionsBean();
            conditions.setTokenPeriodMinutes(5);
            conditions.setOneTimeUse(true);
            samlCallback.setConditions(conditions);
        }
        SamlAssertionWrapper assertion = new SamlAssertionWrapper(samlCallback);
        if (oneTimeUseId != null) {
            assertion.getSaml2().setID(oneTimeUseId);
        }
        if (signed) {
            assertion.signAssertion("myalias", "myAliasPassword", signingCrypto, false);
        }

        // Round-trip the Assertion via DOM, as would happen on receipt of a message
        Document doc = DOMUtils.createDocument();
        Element element = assertion.toDOM(doc);
        // The Assertion must be attached to the Document so that the signature Reference can be resolved
        doc.appendChild(element);
        SamlAssertionWrapper receivedAssertion = new SamlAssertionWrapper(element);
        if (signed) {
            receivedAssertion.verifySignature(new WSSSAMLKeyInfoProcessor(data), data.getSigVerCrypto());
        }

        Credential credential = new Credential();
        credential.setSamlAssertion(receivedAssertion);
        return credential;
    }

    /**
     * An STSTokenValidator whose STS accepts or rejects every token
     */
    private static final class StubSTSTokenValidator extends STSTokenValidator {
        private final boolean stsAccepts;

        StubSTSTokenValidator(boolean alwaysValidateToSts, boolean stsAccepts) {
            super(alwaysValidateToSts);
            this.stsAccepts = stsAccepts;
        }

        @Override
        public Credential validateWithSTS(Credential credential, Message message) throws WSSecurityException {
            if (!stsAccepts) {
                throw new WSSecurityException(WSSecurityException.ErrorCode.FAILURE, "empty",
                                              new Object[] {STS_REJECTED});
            }
            return credential;
        }
    }
}
