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
package org.apache.cxf.rs.security.oauth2.services;

import java.net.URI;
import java.util.Collections;

import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.apache.cxf.jaxrs.json.basic.JsonMapObjectReaderWriter;
import org.apache.cxf.jaxrs.utils.JAXRSUtils;
import org.apache.cxf.rs.security.oauth2.common.Client;
import org.apache.cxf.rs.security.oauth2.common.FormAuthorizationResponse;
import org.apache.cxf.rs.security.oauth2.common.FormTokenResponse;
import org.apache.cxf.rs.security.oauth2.common.OAuthRedirectionState;
import org.apache.cxf.rs.security.oauth2.common.UserSubject;
import org.apache.cxf.rs.security.oauth2.grants.code.AuthorizationCodeDataProvider;
import org.apache.cxf.rs.security.oauth2.grants.code.ServerAuthorizationCodeGrant;
import org.apache.cxf.rs.security.oauth2.provider.OAuthDataProvider;
import org.apache.cxf.rs.security.oauth2.tokens.bearer.BearerAccessToken;
import org.apache.cxf.rs.security.oauth2.utils.OAuthConstants;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for the "iss" authorization response parameter, see RFC 9207.
 */
public class AuthorizationResponseIssuerTest {
    private static final String ISSUER = "https://honest.as.example/tenant";
    private static final String REDIRECT_URI = "https://client.example/cb";

    private final Client client = new Client("client", "secret", true);

    @Test
    public void testCodeResponse() {
        MultivaluedMap<String, String> params = query(createCodeGrant(ISSUER, false));
        assertEquals("code1", params.getFirst(OAuthConstants.AUTHORIZATION_CODE_VALUE));
        assertEquals("state1", params.getFirst(OAuthConstants.STATE));
        assertEquals(Collections.singletonList(ISSUER), params.get(OAuthConstants.ISSUER));
    }

    @Test
    public void testCodeResponseWithoutIssuer() {
        MultivaluedMap<String, String> params = query(createCodeGrant(null, false));
        assertEquals("code1", params.getFirst(OAuthConstants.AUTHORIZATION_CODE_VALUE));
        assertFalse(params.containsKey(OAuthConstants.ISSUER));
    }

    @Test
    public void testCodeFormResponse() {
        assertEquals(ISSUER, ((FormAuthorizationResponse)createCodeGrant(ISSUER, true).getEntity()).getIssuer());
        assertNull(((FormAuthorizationResponse)createCodeGrant(null, true).getEntity()).getIssuer());
    }

    @Test
    public void testCodeErrorResponse() {
        AuthorizationCodeGrantService service = new AuthorizationCodeGrantService();
        service.setIssuer(ISSUER);
        MultivaluedMap<String, String> params =
            query(service.createErrorResponse("state1", REDIRECT_URI, OAuthConstants.ACCESS_DENIED));
        assertEquals(OAuthConstants.ACCESS_DENIED, params.getFirst(OAuthConstants.ERROR_KEY));
        assertEquals(Collections.singletonList(ISSUER), params.get(OAuthConstants.ISSUER));
    }

    @Test
    public void testImplicitResponse() {
        MultivaluedMap<String, String> params = fragment(createImplicitGrant(ISSUER, false));
        assertEquals("token1", params.getFirst(OAuthConstants.ACCESS_TOKEN));
        assertEquals("state1", params.getFirst(OAuthConstants.STATE));
        assertEquals(Collections.singletonList(ISSUER), params.get(OAuthConstants.ISSUER));
    }

    @Test
    public void testImplicitResponseWithoutIssuer() {
        MultivaluedMap<String, String> params = fragment(createImplicitGrant(null, false));
        assertEquals("token1", params.getFirst(OAuthConstants.ACCESS_TOKEN));
        assertFalse(params.containsKey(OAuthConstants.ISSUER));
    }

    @Test
    public void testImplicitFormResponse() {
        assertEquals(ISSUER, ((FormTokenResponse)createImplicitGrant(ISSUER, true).getEntity()).getIssuer());
    }

    @Test
    public void testImplicitErrorResponse() {
        ImplicitGrantService service = new ImplicitGrantService();
        service.setIssuer(ISSUER);
        MultivaluedMap<String, String> params =
            fragment(service.createErrorResponse("state1", REDIRECT_URI, OAuthConstants.ACCESS_DENIED));
        assertEquals(OAuthConstants.ACCESS_DENIED, params.getFirst(OAuthConstants.ERROR_KEY));
        assertEquals(Collections.singletonList(ISSUER), params.get(OAuthConstants.ISSUER));
    }

    @Test
    public void testMetadata() {
        AuthorizationMetadataService service = new AuthorizationMetadataService();
        assertFalse(getMetadata(service).isAuthorizationResponseIssParameterSupported());
        service.setAuthorizationResponseIssParameterSupported(true);
        assertTrue(getMetadata(service).isAuthorizationResponseIssParameterSupported());
    }

    private Response createCodeGrant(String issuer, boolean form) {
        ServerAuthorizationCodeGrant grant = new ServerAuthorizationCodeGrant(client, "code1", 60L, 0L);
        AuthorizationCodeDataProvider provider = mock(AuthorizationCodeDataProvider.class);
        when(provider.createCodeGrant(any())).thenReturn(grant);
        AuthorizationCodeGrantService service = new AuthorizationCodeGrantService();
        service.setDataProvider(provider);
        service.setIssuer(issuer);
        return createGrant(service, form);
    }

    private Response createImplicitGrant(String issuer, boolean form) {
        OAuthDataProvider provider = mock(OAuthDataProvider.class);
        when(provider.createAccessToken(any())).thenReturn(new BearerAccessToken(client, "token1", 60L, 0L));
        ImplicitGrantService service = new ImplicitGrantService();
        service.setDataProvider(provider);
        service.setIssuer(issuer);
        return createGrant(service, form);
    }

    private Response createGrant(RedirectionBasedGrantService service, boolean form) {
        OAuthRedirectionState state = new OAuthRedirectionState();
        state.setClientId(client.getClientId());
        state.setRedirectUri(REDIRECT_URI);
        state.setState("state1");
        if (form) {
            state.getExtraProperties().put(OAuthConstants.RESPONSE_MODE, OAuthConstants.FORM_RESPONSE_MODE);
        }
        return service.createGrant(state, client, Collections.emptyList(), Collections.emptyList(),
                                   new UserSubject("alice"), null);
    }

    private static AuthorizationMetadata getMetadata(AuthorizationMetadataService service) {
        UriInfo ui = mock(UriInfo.class);
        when(ui.getRequestUri()).thenReturn(
            URI.create("https://honest.as.example/.well-known/oauth-authorization-server"));
        return new AuthorizationMetadata(
            new JsonMapObjectReaderWriter().fromJson(service.getConfiguration(ui)));
    }

    private static MultivaluedMap<String, String> query(Response response) {
        return JAXRSUtils.getStructuredParams(response.getLocation().getRawQuery(), "&", true, true);
    }

    private static MultivaluedMap<String, String> fragment(Response response) {
        return JAXRSUtils.getStructuredParams(response.getLocation().getRawFragment(), "&", true, true);
    }
}
