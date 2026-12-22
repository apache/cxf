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

package org.apache.cxf.rs.security.saml;

import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Collections;

import jakarta.ws.rs.NotAuthorizedException;
import jakarta.ws.rs.container.ContainerRequestContext;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.security.transport.TLSSessionInfo;
import org.apache.wss4j.common.cache.MemoryReplayCache;
import org.apache.wss4j.common.cache.ReplayCache;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.common.saml.SAMLCallback;
import org.apache.wss4j.common.saml.SamlAssertionWrapper;
import org.apache.wss4j.common.saml.bean.AuthenticationStatementBean;
import org.apache.wss4j.common.saml.bean.ConditionsBean;
import org.apache.wss4j.common.saml.bean.SubjectBean;
import org.apache.wss4j.common.saml.bean.Version;
import org.apache.wss4j.common.saml.builder.SAML2Constants;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.validate.Credential;
import org.apache.wss4j.dom.validate.SamlAssertionValidator;

import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Tests for the OneTimeUse Condition in AbstractSamlInHandler, using unsigned sender-vouches assertions
 * received over two-way TLS.
 */
public class SamlOneTimeUseTest {

    private final ReplayCache cache = new MemoryReplayCache();
    private final TestHandler handler = new TestHandler();

    @BeforeClass
    public static void init() {
        WSSConfig.init();
    }

    @Test
    public void testReplayIsRejected() throws Exception {
        SamlAssertionWrapper assertion = createAssertion(true, 300);
        handler.validateToken(createMessage(cache), assertion);
        assertRejected(createMessage(cache), assertion);

        // Another assertion is still accepted
        handler.validateToken(createMessage(cache), createAssertion(true, 300));
    }

    @Test
    public void testAssertionWithoutConditionCanBeReused() throws Exception {
        SamlAssertionWrapper assertion = createAssertion(false, 300);
        handler.validateToken(createMessage(cache), assertion);
        handler.validateToken(createMessage(cache), assertion);
        assertFalse(cache.contains(assertion.getId()));
    }

    @Test
    public void testDisabled() throws Exception {
        for (String key : new String[] {"security.enable.saml.cache", "ws-security.enable.saml.cache"}) {
            SamlAssertionWrapper assertion = createAssertion(true, 300);
            for (int i = 0; i < 2; i++) {
                Message message = createMessage(cache);
                message.put(key, "false");
                handler.validateToken(message, assertion);
            }
            assertFalse(cache.contains(assertion.getId()));
        }
    }

    @Test
    public void testRejectedAssertionIsNotCached() throws Exception {
        SamlAssertionWrapper assertion = createAssertion(true, 300);
        handler.confirmSubject = false;
        assertRejected(createMessage(cache), assertion);
        assertFalse(cache.contains(assertion.getId()));

        handler.confirmSubject = true;
        handler.validateToken(createMessage(cache), assertion);
        assertTrue(cache.contains(assertion.getId()));
    }

    @Test
    public void testAssertionThatOutlivesTheCacheIsRejected() throws Exception {
        SamlAssertionWrapper assertion = createAssertion(true, 2 * MemoryReplayCache.MAX_TTL);
        assertRejected(createMessage(cache), assertion);

        // The setting of the configured Validator is used
        SamlAssertionValidator validator = new SamlAssertionValidator();
        validator.setAllowOneTimeUseBeyondCacheTTL(true);
        handler.setValidator(validator);
        handler.validateToken(createMessage(cache), assertion);
        assertRejected(createMessage(cache), assertion);
    }

    @Test
    public void testNoCacheAvailableIsRejected() throws Exception {
        // There is no endpoint to store a default cache on
        assertRejected(createMessage(null), createAssertion(true, 300));
        handler.validateToken(createMessage(null), createAssertion(false, 300));
    }

    @Test
    public void testCacheSetByCustomValidator() throws Exception {
        handler.setValidator(new SamlAssertionValidator() {
            @Override
            public Credential validate(Credential credential, RequestData data) throws WSSecurityException {
                data.setSamlOneTimeUseReplayCache(cache);
                return super.validate(credential, data);
            }
        });
        SamlAssertionWrapper assertion = createAssertion(true, 300);
        handler.validateToken(createMessage(cache), assertion);
        assertRejected(createMessage(cache), assertion);
    }

    private void assertRejected(Message message, SamlAssertionWrapper assertion) {
        assertThrows(NotAuthorizedException.class, () -> handler.validateToken(message, assertion));
    }

    private static Message createMessage(ReplayCache replayCache) {
        Message message = new MessageImpl();
        message.setExchange(new ExchangeImpl());
        message.getExchange().setInMessage(message);
        message.put(TLSSessionInfo.class, new TLSSessionInfo("", null, new Certificate[] {
            (X509Certificate)null
        }));
        if (replayCache != null) {
            message.put(SamlOneTimeUseValidator.SAML_ONE_TIME_USE_CACHE_INSTANCE, replayCache);
        }
        return message;
    }

    private static SamlAssertionWrapper createAssertion(boolean oneTimeUse, long validity) throws Exception {
        SAMLCallback callback = new SAMLCallback();
        callback.setSamlVersion(Version.SAML_20);
        callback.setIssuer("issuer");
        SubjectBean subject = new SubjectBean("alice", null, SAML2Constants.CONF_SENDER_VOUCHES);
        callback.setSubject(subject);
        ConditionsBean conditions = new ConditionsBean();
        conditions.setNotBefore(Instant.now().minusSeconds(5));
        conditions.setNotAfter(Instant.now().plusSeconds(validity));
        conditions.setOneTimeUse(oneTimeUse);
        callback.setConditions(conditions);
        AuthenticationStatementBean authn = new AuthenticationStatementBean();
        authn.setSubject(subject);
        authn.setAuthenticationMethod("Password");
        callback.setAuthenticationStatementData(Collections.singletonList(authn));
        return new SamlAssertionWrapper(callback);
    }

    private static final class TestHandler extends AbstractSamlInHandler {
        private boolean confirmSubject = true;

        @Override
        public void filter(ContainerRequestContext context) {
            // not used
        }

        @Override
        protected void checkSubjectConfirmationData(Message message, SamlAssertionWrapper assertion) {
            if (!confirmSubject) {
                throwFault("Holder Of Key claim fails", null);
            }
            super.checkSubjectConfirmationData(message, assertion);
        }
    }
}
