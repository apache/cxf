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

package org.apache.cxf.transport.http;

import java.net.Authenticator;
import java.net.Authenticator.RequestorType;
import java.net.PasswordAuthentication;
import java.net.URL;
import java.util.Collections;
import java.util.TreeSet;

import org.apache.cxf.configuration.security.AuthorizationPolicy;
import org.apache.cxf.configuration.security.ProxyAuthorizationPolicy;
import org.apache.cxf.endpoint.ConduitSelector;
import org.apache.cxf.endpoint.UpfrontConduitSelector;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.phase.PhaseInterceptorChain;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The credentials of a conduit are only for the address that the conduit is calling.
 */
public class CXFAuthenticatorTest {
    private static final String TARGET = "http://target.example/service";

    @Before
    public void setUp() {
        Authenticator.setDefault(new CXFAuthenticator());
    }

    @After
    public void tearDown() {
        Authenticator.setDefault(null);
        // so that the next conduit installs it again
        CXFAuthenticator.instance = null;
    }

    @Test
    public void testTarget() throws Exception {
        assertCredentials("user", request(TARGET, TARGET, "ntlm", RequestorType.SERVER));
        assertCredentials("user", request(TARGET, "http://TARGET.example:80/other", "ntlm", RequestorType.SERVER));
        assertCredentials("user", request("https://target_1.example:8443/service",
                                          "https://target_1.example:8443/service", "ntlm", RequestorType.SERVER));
    }

    @Test
    public void testTargetBasicAndDigest() throws Exception {
        assertNull(request(TARGET, TARGET, "basic", RequestorType.SERVER));
        assertNull(request(TARGET, TARGET, "digest", RequestorType.SERVER));
    }

    @Test
    public void testOtherServer() throws Exception {
        assertNull(request(TARGET, "http://other.example/service", "ntlm", RequestorType.SERVER));
        assertNull(request(TARGET, "http://target.example:8080/service", "ntlm", RequestorType.SERVER));
        assertNull(request(TARGET, "https://target.example/service", "ntlm", RequestorType.SERVER));
        assertNull(request(TARGET, "https://target.example:80/service", "ntlm", RequestorType.SERVER));
    }

    @Test
    public void testProxyForTarget() throws Exception {
        assertCredentials("proxy-user", request(TARGET, TARGET, "basic", RequestorType.PROXY));
        assertCredentials("proxy-user", request(TARGET, TARGET, "ntlm", RequestorType.PROXY));
    }

    @Test
    public void testProxyForOtherServer() throws Exception {
        assertNull(request(TARGET, "http://other.example/service", "basic", RequestorType.PROXY));
        assertNull(request(TARGET, "http://other.example/service", "ntlm", RequestorType.PROXY));
    }

    @Test
    public void testNoAddress() throws Exception {
        assertNull(request(null, TARGET, "ntlm", RequestorType.SERVER));
        assertNull(request(null, TARGET, "basic", RequestorType.PROXY));
    }

    @Test
    public void testNoCurrentMessage() throws Exception {
        assertNull(requestAuthentication(new URL(TARGET), "ntlm", RequestorType.SERVER));
    }

    private static void assertCredentials(String userName, PasswordAuthentication authentication) {
        assertNotNull("No credentials", authentication);
        assertEquals(userName, authentication.getUserName());
    }

    /**
     * Asks for credentials for the requesting URL, while a conduit is calling the address.
     */
    private static PasswordAuthentication request(String address, String requestingURL, String scheme,
                                                  RequestorType type) throws Exception {
        final AuthorizationPolicy authorization = new AuthorizationPolicy();
        authorization.setUserName("user");
        authorization.setPassword("password");
        final ProxyAuthorizationPolicy proxyAuthorization = new ProxyAuthorizationPolicy();
        proxyAuthorization.setUserName("proxy-user");
        proxyAuthorization.setPassword("proxy-password");
        final HTTPConduit conduit = mock(HTTPConduit.class);
        when(conduit.getAuthorization()).thenReturn(authorization);
        when(conduit.getProxyAuthorization()).thenReturn(proxyAuthorization);

        final Message message = new MessageImpl();
        final Exchange exchange = new ExchangeImpl();
        exchange.put(ConduitSelector.class, new UpfrontConduitSelector(conduit));
        exchange.setOutMessage(message);
        message.setExchange(exchange);
        if (address != null) {
            message.put(HTTPConduit.KEY_HTTP_CONNECTION_ADDRESS, new Address(address));
        }

        final URL url = new URL(requestingURL);
        final PasswordAuthentication[] result = new PasswordAuthentication[1];
        final PhaseInterceptorChain chain =
            new PhaseInterceptorChain(new TreeSet<>(Collections.singleton(new Phase(Phase.SEND, 1))));
        chain.add(new AbstractPhaseInterceptor<Message>(Phase.SEND) {
            @Override
            public void handleMessage(Message m) {
                result[0] = requestAuthentication(url, scheme, type);
            }
        });
        message.setInterceptorChain(chain);
        chain.doIntercept(message);
        assertNull("Unexpected fault", message.getContent(Exception.class));
        return result[0];
    }

    private static PasswordAuthentication requestAuthentication(URL url, String scheme, RequestorType type) {
        final boolean proxy = type == RequestorType.PROXY;
        return Authenticator.requestPasswordAuthentication(proxy ? "proxy.example" : url.getHost(), null,
            proxy ? 3128 : url.getPort(), url.getProtocol(), "", scheme, url, type);
    }
}
