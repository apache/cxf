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

package org.apache.cxf.transport.http.asyncclient.hc5;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.WebServiceException;
import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.configuration.security.ProxyAuthorizationPolicy;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.endpoint.Endpoint;
import org.apache.cxf.endpoint.UpfrontConduitSelector;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transport.http.HTTPConduitFactory;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.apache.hello_world_soap_http.Greeter;
import org.apache.hello_world_soap_http.SOAPService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * The proxy credentials are only for the proxy: a target server that asks for authentication must not get them.
 */
@RunWith(Parameterized.class)
public class AsyncHTTPConduitProxyCredentialsTest {
    private static final String CREDENTIALS = "Basic " + Base64.getEncoder()
        .encodeToString("proxy-user:proxy-password".getBytes(StandardCharsets.UTF_8));

    private final boolean urlConnection;
    private final List<String> authorizations = new CopyOnWriteArrayList<>();
    private final List<String> proxyAuthorizations = new CopyOnWriteArrayList<>();

    private Bus bus;
    private HttpServer target;
    private HttpServer proxy;

    public AsyncHTTPConduitProxyCredentialsTest(boolean urlConnection) {
        this.urlConnection = urlConnection;
    }

    @Parameters(name = "urlConnection={0}")
    public static Collection<Object[]> parameters() {
        return Arrays.asList(new Object[][] {{false}, {true}});
    }

    @Before
    public void setUp() throws Exception {
        bus = BusFactory.newInstance().createBus();
        BusFactory.setThreadDefaultBus(bus);
        target = startServer(false);
        proxy = startServer(true);
    }

    @After
    public void tearDown() {
        target.stop(0);
        proxy.stop(0);
        bus.shutdown(true);
        BusFactory.setThreadDefaultBus(null);
    }

    @Test
    public void testTargetChallengeWithoutProxy() throws Exception {
        invoke(targetAddress(), new HTTPClientPolicy());

        assertNoAuthorization();
    }

    @Test
    public void testTargetChallengeForNonProxyHost() throws Exception {
        final HTTPClientPolicy policy = proxyPolicy();
        policy.setNonProxyHosts("localhost");

        invoke(targetAddress(), policy);

        assertNoAuthorization();
        assertTrue("The proxy was used", proxyAuthorizations.isEmpty());
    }

    @Test
    public void testTargetChallengeThroughProxy() throws Exception {
        // the proxy asks for authentication first, and then passes on the challenge of the target
        invoke("http://target.invalid/SoapContext/SoapPort", proxyPolicy());

        assertTrue("The proxy got " + proxyAuthorizations, proxyAuthorizations.contains(CREDENTIALS));
        assertNoAuthorization();
    }

    private void assertNoAuthorization() {
        assertFalse("The target got no request", authorizations.isEmpty());
        for (String authorization : authorizations) {
            assertEquals("The target got credentials", "none", authorization);
        }
    }

    private void invoke(String address, HTTPClientPolicy policy) throws Exception {
        final Greeter greeter = new SOAPService().getSoapPort();
        final Client client = ClientProxy.getClient(greeter);
        final Endpoint endpoint = client.getEndpoint();
        final EndpointInfo endpointInfo = endpoint.getEndpointInfo();
        final AsyncHTTPConduitFactory factory =
            (AsyncHTTPConduitFactory)bus.getExtension(HTTPConduitFactory.class);
        final HTTPConduit conduit = urlConnection
            ? new URLConnectionAsyncHTTPConduit(bus, endpointInfo, null, factory)
            : new AsyncHTTPConduit(bus, endpointInfo, null, factory);
        conduit.finalizeConfig();
        final UpfrontConduitSelector selector = new UpfrontConduitSelector(conduit);
        selector.setEndpoint(endpoint);
        client.setConduitSelector(selector);

        policy.setReceiveTimeout(20000);
        // keeps a copy of the request, so that it can be sent again with credentials
        policy.setAutoRedirect(true);
        conduit.setClient(policy);

        final ProxyAuthorizationPolicy proxyAuthorization = new ProxyAuthorizationPolicy();
        // not Basic, so that the credentials are only sent when the proxy asks for them
        proxyAuthorization.setAuthorizationType("Digest");
        proxyAuthorization.setUserName("proxy-user");
        proxyAuthorization.setPassword("proxy-password");
        conduit.setProxyAuthorization(proxyAuthorization);

        final BindingProvider provider = (BindingProvider)greeter;
        provider.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, address);
        provider.getRequestContext().put(AsyncHTTPConduit.USE_ASYNC, Boolean.TRUE);

        try {
            greeter.greetMe("test");
            fail("The target does not accept any request");
        } catch (WebServiceException ex) {
            // expected, only the received headers matter
        }
    }

    private String targetAddress() {
        return "http://localhost:" + target.getAddress().getPort() + "/SoapContext/SoapPort";
    }

    private HTTPClientPolicy proxyPolicy() {
        final HTTPClientPolicy policy = new HTTPClientPolicy();
        policy.setProxyServer("localhost");
        policy.setProxyServerPort(proxy.getAddress().getPort());
        return policy;
    }

    private HttpServer startServer(boolean isProxy) throws IOException {
        final HttpServer server =
            HttpServer.create(new InetSocketAddress(InetAddress.getByName("localhost"), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            if (isProxy) {
                final String proxyAuthorization = getHeader(exchange, "Proxy-Authorization");
                proxyAuthorizations.add(proxyAuthorization);
                if (!CREDENTIALS.equals(proxyAuthorization)) {
                    respond(exchange, 407, "Proxy-Authenticate", "Basic realm=\"proxy\"");
                    return;
                }
            }
            final String authorization = getHeader(exchange, "Authorization");
            authorizations.add(authorization);
            respond(exchange, 401, "WWW-Authenticate", "Basic realm=\"target\"");
        });
        server.start();
        return server;
    }

    private static String getHeader(HttpExchange exchange, String name) {
        final String value = exchange.getRequestHeaders().getFirst(name);
        return value == null ? "none" : value;
    }

    private static void respond(HttpExchange exchange, int status, String name, String value) throws IOException {
        exchange.getResponseHeaders().add(name, value);
        exchange.sendResponseHeaders(status, -1);
        exchange.close();
    }
}
