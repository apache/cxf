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
package org.apache.cxf.rs.security.oauth2.client;

import java.net.URI;
import java.security.Principal;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.UriInfo;
import org.apache.cxf.jaxrs.utils.JAXRSUtils;

import org.junit.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for the validation of the "iss" authorization response parameter, see RFC 9207.
 */
public class ClientCodeRequestFilterIssuerTest {
    private static final String ISSUER = "https://honest.as.example/tenant";
    private static final String ENCODED_ISSUER = "https%3A%2F%2Fhonest.as.example%2Ftenant";

    @Test
    public void testExpectedIssuer() throws Exception {
        assertAccepted(ISSUER, "code=1&state=2&iss=" + ENCODED_ISSUER);
        assertAccepted(ISSUER, "code=1&state=2&iss=" + ISSUER);
    }

    @Test
    public void testExpectedIssuerDecodedParameters() throws Exception {
        TestFilter filter = new TestFilter(ISSUER);
        filter.setDecodeRequestParameters(true);
        filter.filter(createContext("code=1&state=2&iss=" + ENCODED_ISSUER));
        assertTrue(filter.processed);
    }

    @Test
    public void testIssuerNotChecked() throws Exception {
        assertAccepted(null, "code=1&state=2");
        assertAccepted(null, "code=1&state=2&iss=https%3A%2F%2Fattacker.example");
    }

    @Test
    public void testMissingIssuer() throws Exception {
        assertRejected("code=1&state=2");
        assertRejected("code=1&state=2&iss=");
    }

    @Test
    public void testUnexpectedIssuer() throws Exception {
        assertRejected("code=1&state=2&iss=https%3A%2F%2Fattacker.example");
        // no normalization
        assertRejected("code=1&state=2&iss=" + ENCODED_ISSUER + "%2F");
        assertRejected("code=1&state=2&iss=HTTPS%3A%2F%2Fhonest.as.example%2Ftenant");
    }

    @Test
    public void testMalformedIssuer() throws Exception {
        assertRejected("code=1&state=2&iss=%zz");
        assertRejected("code=1&state=2&iss=%");
        assertRejected("code=1&state=2&iss=%4");
    }

    @Test
    public void testRepeatedIssuer() throws Exception {
        assertRejected("code=1&state=2&iss=" + ENCODED_ISSUER + "&iss=https%3A%2F%2Fattacker.example");
        assertRejected("code=1&state=2&iss=" + ENCODED_ISSUER + "&iss=" + ENCODED_ISSUER);
    }

    @Test
    public void testErrorResponse() throws Exception {
        assertAccepted(ISSUER, "error=access_denied&state=2&iss=" + ENCODED_ISSUER);
        assertRejected("error=access_denied&state=2&iss=https%3A%2F%2Fattacker.example");
        assertRejected("error=access_denied&state=2");
    }

    private static void assertAccepted(String issuer, String query) throws Exception {
        TestFilter filter = new TestFilter(issuer);
        ContainerRequestContext rc = createContext(query);
        filter.filter(rc);
        assertTrue(filter.processed);
        verify(rc, never()).abortWith(any());
    }

    private static void assertRejected(String query) throws Exception {
        TestFilter filter = new TestFilter(ISSUER);
        ContainerRequestContext rc = createContext(query);
        filter.filter(rc);
        // neither the state nor the code have been used
        assertFalse(filter.processed);
        ArgumentCaptor<Response> response = ArgumentCaptor.forClass(Response.class);
        verify(rc).abortWith(response.capture());
        assertEquals(401, response.getValue().getStatus());
    }

    private static ContainerRequestContext createContext(String query) {
        UriInfo ui = mock(UriInfo.class);
        when(ui.getAbsolutePath()).thenReturn(URI.create("https://client.example/complete"));
        when(ui.getQueryParameters()).thenAnswer(i -> parse(query, true));
        when(ui.getQueryParameters(anyBoolean())).thenAnswer(i -> parse(query, i.getArgument(0)));
        SecurityContext sc = mock(SecurityContext.class);
        when(sc.getUserPrincipal()).thenReturn(mock(Principal.class));
        ContainerRequestContext rc = mock(ContainerRequestContext.class);
        when(rc.getUriInfo()).thenReturn(ui);
        when(rc.getSecurityContext()).thenReturn(sc);
        return rc;
    }

    private static MultivaluedMap<String, String> parse(String query, boolean decode) {
        return JAXRSUtils.getStructuredParams(query, "&", decode, decode);
    }

    private static class TestFilter extends ClientCodeRequestFilter {
        private boolean processed;

        TestFilter(String issuer) {
            setStartUri("start");
            setCompleteUri("complete");
            setIssuer(issuer);
        }

        @Override
        protected void processCodeResponse(ContainerRequestContext rc,
                                           UriInfo ui,
                                           MultivaluedMap<String, String> requestParams) {
            processed = true;
        }
    }
}
