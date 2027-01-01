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

import java.lang.reflect.Field;
import java.net.URI;
import java.security.Principal;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;
import org.apache.cxf.jaxrs.impl.MetadataMap;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.PhaseInterceptorChain;

import org.junit.After;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class ClientCodeRequestFilterTest {

    private static final String AS_URI = "https://as.example.com/authorize";

    @After
    public void clearCurrentMessage() throws Exception {
        setThreadLocalMessage(null);
    }

    @Test
    public void testRefererCompleteUriDoesNotLeakIntoTheNextRequest() throws Exception {
        ClientCodeRequestFilter filter = newFilter();

        // A request carrying a Referer from the authorization service, so the filter derives
        // the complete URI from it
        filter.filter(newRequestContext("https://app.example.com/attacker", AS_URI));

        // An unrelated request of another user, with no Referer
        ContainerRequestContext rc = newRequestContext("https://app.example.com/service", null);
        filter.filter(rc);

        assertEquals("https://app.example.com/service", redirectUriOf(rc));
    }

    @Test
    public void testRefererCompleteUriAppliesToItsOwnRequest() throws Exception {
        ClientCodeRequestFilter filter = newFilter();

        ContainerRequestContext rc = newRequestContext("https://app.example.com/service", AS_URI);
        filter.filter(rc);

        // Neither the start nor the end of the code flow: the request URI is the complete URI,
        // so no new code request is made for it
        ArgumentCaptor<Response> captor = ArgumentCaptor.forClass(Response.class);
        verify(rc).abortWith(captor.capture());
        assertEquals(401, captor.getValue().getStatus());
    }

    @Test
    public void testConfiguredCompleteUriIsUsedAsRedirectUri() throws Exception {
        ClientCodeRequestFilter filter = newFilter();
        filter.setCompleteUri("https://app.example.com/complete");

        ContainerRequestContext rc = newRequestContext("https://app.example.com/service", null);
        filter.filter(rc);

        assertEquals("https://app.example.com/complete", redirectUriOf(rc));
    }

    private static ClientCodeRequestFilter newFilter() {
        ClientCodeRequestFilter filter = new ClientCodeRequestFilter();
        filter.setAuthorizationServiceUri(AS_URI);
        filter.setConsumer(new Consumer("client-id", "client-secret"));
        filter.setScopes("read");
        return filter;
    }

    private static ContainerRequestContext newRequestContext(String absolutePath, String referer)
        throws Exception {
        URI uri = URI.create(absolutePath);

        UriInfo ui = mock(UriInfo.class);
        when(ui.getAbsolutePath()).thenReturn(uri);
        when(ui.getRequestUri()).thenReturn(uri);
        when(ui.getQueryParameters()).thenReturn(new MetadataMap<String, String>());
        when(ui.getQueryParameters(anyBoolean())).thenReturn(new MetadataMap<String, String>());
        when(ui.getBaseUriBuilder()).thenReturn(UriBuilder.fromUri("https://app.example.com/"));

        Principal principal = mock(Principal.class);
        when(principal.getName()).thenReturn("alice");
        SecurityContext sc = mock(SecurityContext.class);
        when(sc.getUserPrincipal()).thenReturn(principal);

        ContainerRequestContext rc = mock(ContainerRequestContext.class);
        when(rc.getUriInfo()).thenReturn(ui);
        when(rc.getSecurityContext()).thenReturn(sc);
        when(rc.getHeaderString("Referer")).thenReturn(referer);

        Message message = new MessageImpl();
        setThreadLocalMessage(message);

        return rc;
    }

    private static String redirectUriOf(ContainerRequestContext rc) {
        ArgumentCaptor<Response> captor = ArgumentCaptor.forClass(Response.class);
        verify(rc).abortWith(captor.capture());
        Response response = captor.getValue();
        assertEquals(303, response.getStatus());
        String location = response.getLocation().toString();
        String marker = "redirect_uri=";
        int start = location.indexOf(marker);
        assertTrue("No redirect_uri in " + location, start >= 0);
        start += marker.length();
        int end = location.indexOf('&', start);
        String value = end < 0 ? location.substring(start) : location.substring(start, end);
        return java.net.URLDecoder.decode(value, java.nio.charset.StandardCharsets.UTF_8);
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
