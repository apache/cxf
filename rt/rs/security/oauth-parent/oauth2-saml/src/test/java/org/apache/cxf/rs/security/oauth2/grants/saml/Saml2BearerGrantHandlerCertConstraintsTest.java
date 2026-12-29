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
package org.apache.cxf.rs.security.oauth2.grants.saml;

import java.io.InputStream;
import java.security.KeyStore;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import org.apache.cxf.helpers.DOMUtils;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.rs.security.oauth2.provider.OAuthServiceException;
import org.apache.cxf.rs.security.oauth2.saml.SamlOAuthValidator;
import org.apache.cxf.rt.security.SecurityConstants;
import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.Merlin;
import org.apache.wss4j.common.saml.SAMLCallback;
import org.apache.wss4j.common.saml.SamlAssertionWrapper;
import org.apache.wss4j.common.saml.bean.SubjectBean;
import org.apache.wss4j.common.saml.bean.Version;
import org.apache.wss4j.common.saml.builder.SAML2Constants;
import org.apache.wss4j.dom.engine.WSSConfig;

import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertThrows;

/**
 * Check that SecurityConstants.SUBJECT_CERT_CONSTRAINTS is applied by the Saml2BearerGrantHandler when
 * validating the signature of a SAML Assertion.
 */
public class Saml2BearerGrantHandlerCertConstraintsTest {

    private static Crypto signingCrypto;
    private static Crypto caOnlyCrypto;

    @BeforeClass
    public static void setUp() throws Exception {
        WSSConfig.init();

        KeyStore keyStore = KeyStore.getInstance("JKS");
        try (InputStream is =
                 Saml2BearerGrantHandlerCertConstraintsTest.class.getResourceAsStream("/alice.jks")) {
            keyStore.load(is, "password".toCharArray());
        }
        Merlin merlin = new Merlin();
        merlin.setKeyStore(keyStore);
        signingCrypto = merlin;

        // Only trust the CA, so that the signing certificate is validated via chain trust
        KeyStore trustStore = KeyStore.getInstance("JKS");
        trustStore.load(null, null);
        trustStore.setCertificateEntry("cxfca", keyStore.getCertificate("cxfca"));
        Merlin caMerlin = new Merlin();
        caMerlin.setTrustStore(trustStore);
        caOnlyCrypto = caMerlin;
    }

    @Test
    public void testNoConstraints() throws Exception {
        validate(null, null);
    }

    @Test
    public void testMatchingConstraint() throws Exception {
        validate(".*CN=alice.*", null);
    }

    @Test
    public void testNonMatchingConstraint() throws Exception {
        assertThrows(OAuthServiceException.class, () -> validate(".*CN=Lab STS.*", null));
    }

    @Test
    public void testListWithMatchingConstraint() throws Exception {
        validate(".*CN=bob.*, .*CN=alice.*", null);
    }

    @Test
    public void testListWithNoMatchingConstraint() throws Exception {
        assertThrows(OAuthServiceException.class, () -> validate(".*CN=bob.*, .*CN=Lab STS.*", null));
    }

    @Test
    public void testListWithMatchingConstraintCustomSeparator() throws Exception {
        // The constraints contain commas, so a different separator is needed
        validate(".*CN=bob,\\s?OU=eng.*;.*CN=alice,\\s?OU=eng.*", ";");
    }

    @Test
    public void testListWithNoMatchingConstraintCustomSeparator() throws Exception {
        assertThrows(OAuthServiceException.class,
            () -> validate(".*CN=bob,\\s?OU=eng.*;.*CN=carol,\\s?OU=eng.*", ";"));
    }

    private static void validate(String constraints, String separator) throws Exception {
        Message message = new MessageImpl();
        message.put(SecurityConstants.SIGNATURE_CRYPTO, caOnlyCrypto);
        if (constraints != null) {
            message.put(SecurityConstants.SUBJECT_CERT_CONSTRAINTS, constraints);
        }
        if (separator != null) {
            message.put(SecurityConstants.CERT_CONSTRAINTS_SEPARATOR, separator);
        }

        Saml2BearerGrantHandler handler = new Saml2BearerGrantHandler();
        // The OAuth-specific checks (audience, issuer, replay) are not relevant to this test
        handler.setSamlOAuthValidator(new SamlOAuthValidator() {
            @Override
            public void validate(Message m, SamlAssertionWrapper wrapper) {
                // complete
            }
        });
        handler.validateToken(message, createSignedAssertion());
    }

    private static SamlAssertionWrapper createSignedAssertion() throws Exception {
        SAMLCallback callback = new SAMLCallback();
        callback.setSamlVersion(Version.SAML_20);
        callback.setIssuer("sts");
        callback.setSubject(new SubjectBean("administrator", null, SAML2Constants.CONF_BEARER));

        SamlAssertionWrapper assertion = new SamlAssertionWrapper(callback);
        assertion.signAssertion("alice", "password", signingCrypto, false);

        Document doc = DOMUtils.createDocument();
        Element element = assertion.toDOM(doc);
        doc.appendChild(element);
        return new SamlAssertionWrapper(element);
    }
}
