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
package org.apache.cxf.rs.security.oidc.idp;

import java.util.Collections;
import java.util.List;

import jakarta.ws.rs.core.MultivaluedMap;
import org.apache.cxf.jaxrs.utils.JAXRSUtils;
import org.apache.cxf.rs.security.oauth2.common.Client;
import org.apache.cxf.rs.security.oauth2.common.OAuthRedirectionState;
import org.apache.cxf.rs.security.oauth2.common.ServerAccessToken;
import org.apache.cxf.rs.security.oauth2.common.UserSubject;
import org.apache.cxf.rs.security.oauth2.grants.code.ServerAuthorizationCodeGrant;
import org.apache.cxf.rs.security.oauth2.utils.OAuthConstants;
import org.apache.cxf.rs.security.oidc.utils.OidcUtils;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/**
 * Tests for the "iss" authorization response parameter in the Implicit and Hybrid flows, see RFC 9207.
 */
public class OidcAuthorizationResponseIssuerTest {
    private static final String ISSUER = "https://honest.as.example/tenant";

    private final Client client = new Client("client", "secret", true);
    private final UserSubject subject = new UserSubject("alice");

    @Before
    public void setUp() {
        subject.getProperties().put(OidcUtils.ID_TOKEN, "idtoken1");
    }

    @Test
    public void testImplicitResponse() {
        OidcImplicitService service = new OidcImplicitService();
        MultivaluedMap<String, String> params = createRedirectResponse(service, OidcUtils.ID_TOKEN_RESPONSE_TYPE);
        assertEquals("idtoken1", params.getFirst(OidcUtils.ID_TOKEN));
        assertFalse(params.containsKey(OAuthConstants.ISSUER));

        service.setIssuer(ISSUER);
        params = createRedirectResponse(service, OidcUtils.ID_TOKEN_RESPONSE_TYPE);
        assertEquals("idtoken1", params.getFirst(OidcUtils.ID_TOKEN));
        assertEquals(Collections.singletonList(ISSUER), params.get(OAuthConstants.ISSUER));
    }

    @Test
    public void testImplicitFormResponse() {
        OidcImplicitService service = new OidcImplicitService();
        service.setIssuer(ISSUER);
        assertEquals(ISSUER, service.prepareFormResponse(createState(OidcUtils.ID_TOKEN_RESPONSE_TYPE), client,
            Collections.emptyList(), Collections.emptyList(), subject, null).getIssuer());
    }

    @Test
    public void testHybridResponse() {
        MultivaluedMap<String, String> params =
            createRedirectResponse(createHybridService(), OidcUtils.CODE_ID_TOKEN_RESPONSE_TYPE);
        assertEquals("code1", params.getFirst(OAuthConstants.AUTHORIZATION_CODE_VALUE));
        assertEquals("idtoken1", params.getFirst(OidcUtils.ID_TOKEN));
        assertEquals(Collections.singletonList(ISSUER), params.get(OAuthConstants.ISSUER));
    }

    @Test
    public void testHybridFormResponse() {
        assertEquals(ISSUER, createHybridService().prepareFormResponse(
            createState(OidcUtils.CODE_ID_TOKEN_RESPONSE_TYPE), client,
            Collections.emptyList(), Collections.emptyList(), subject, null).getIssuer());
    }

    private OidcHybridService createHybridService() {
        OidcHybridService service = new OidcHybridService() {
            @Override
            protected ServerAuthorizationCodeGrant prepareHybrideCode(OAuthRedirectionState state,
                                                                      Client c,
                                                                      List<String> requestedScope,
                                                                      List<String> approvedScope,
                                                                      UserSubject userSubject,
                                                                      ServerAccessToken preAuthorizedToken) {
                return new ServerAuthorizationCodeGrant(c, "code1", 60L, 0L);
            }
        };
        service.setIssuer(ISSUER);
        return service;
    }

    private MultivaluedMap<String, String> createRedirectResponse(OidcImplicitService service, String responseType) {
        String uri = service.prepareRedirectResponse(createState(responseType), client,
            Collections.emptyList(), Collections.emptyList(), subject, null).toString();
        return JAXRSUtils.getStructuredParams(uri.substring(uri.indexOf('#') + 1), "&", true, true);
    }

    private OAuthRedirectionState createState(String responseType) {
        OAuthRedirectionState state = new OAuthRedirectionState();
        state.setClientId(client.getClientId());
        state.setRedirectUri("https://client.example/cb");
        state.setState("state1");
        state.setResponseType(responseType);
        return state;
    }
}
