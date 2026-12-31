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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.Collection;
import java.util.concurrent.atomic.AtomicInteger;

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
import org.apache.cxf.message.Message;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transport.http.HTTPConduitFactory;
import org.apache.cxf.transport.http.Headers;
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
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * A request must not be sent again and again to a server that always asks for authorization.
 */
@RunWith(Parameterized.class)
public class AsyncHTTPConduitAuthorizationRetransmitTest {
    // the server gives up after this number of requests, so that the test ends
    private static final int MAX_REQUESTS = 20;

    private final boolean urlConnection;
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicInteger acceptedRequests = new AtomicInteger();

    private Bus bus;
    private HttpServer server;
    private volatile int status;
    private volatile String challenge;
    private volatile boolean useProxy;

    public AsyncHTTPConduitAuthorizationRetransmitTest(boolean urlConnection) {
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
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("localhost"), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            if (useProxy) {
                // the proxy only accepts Digest, and then passes on the response of the target
                final String authorization = exchange.getRequestHeaders().getFirst("Proxy-Authorization");
                final boolean accepted = authorization != null && authorization.startsWith("Digest");
                if (accepted) {
                    acceptedRequests.incrementAndGet();
                }
                exchange.getResponseHeaders().add("Proxy-Authenticate", accepted ? "Basic realm=\"target\""
                    : "Digest realm=\"proxy\", nonce=\"nonce\", qop=\"auth\"");
            } else if (challenge != null) {
                exchange.getResponseHeaders().add(challenge, "Basic realm=\"test\"");
            }
            exchange.sendResponseHeaders(requests.incrementAndGet() > MAX_REQUESTS ? 500 : status, -1);
            exchange.close();
        });
        server.start();
    }

    @After
    public void tearDown() {
        server.stop(0);
        bus.shutdown(true);
        BusFactory.setThreadDefaultBus(null);
    }

    @Test
    public void testProxyAuthenticationRequiredWithoutProxy() throws Exception {
        status = 407;
        challenge = "Proxy-Authenticate";

        invoke();

        assertEquals("Wrong number of requests", 2, requests.get());
    }

    @Test
    public void testUnauthorizedWithoutChallenge() throws Exception {
        status = 401;

        invoke();

        assertEquals("Wrong number of requests", 2, requests.get());
    }

    @Test
    public void testProxyAuthenticationRequiredByTargetBehindProxy() throws Exception {
        status = 407;
        useProxy = true;

        invoke();

        assertTrue("The proxy did not accept any request", acceptedRequests.get() > 0);
        assertTrue("Too many requests: " + requests.get(), requests.get() < MAX_REQUESTS);
    }

    private void invoke() throws Exception {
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

        final HTTPClientPolicy policy = new HTTPClientPolicy();
        policy.setReceiveTimeout(20000);
        // keeps a copy of the request, so that it can be sent again
        policy.setAutoRedirect(true);
        conduit.setClient(policy);

        String address = "http://localhost:" + server.getAddress().getPort() + "/SoapContext/SoapPort";
        if (useProxy) {
            address = "http://target.invalid/SoapContext/SoapPort";
            policy.setAllowChunking(false);
            policy.setProxyServer("localhost");
            policy.setProxyServerPort(server.getAddress().getPort());
            final ProxyAuthorizationPolicy proxyAuthorization = new ProxyAuthorizationPolicy();
            proxyAuthorization.setAuthorizationType("Digest");
            proxyAuthorization.setUserName("proxy-user");
            proxyAuthorization.setPassword("proxy-password");
            conduit.setProxyAuthorization(proxyAuthorization);
        }

        final BindingProvider provider = (BindingProvider)greeter;
        provider.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, address);
        provider.getRequestContext().put(AsyncHTTPConduit.USE_ASYNC, Boolean.TRUE);
        if (useProxy) {
            // HttpClient only sends a request again by itself if it has no body to stream
            provider.getRequestContext().put(Message.HTTP_REQUEST_METHOD, "GET");
            provider.getRequestContext().put(Headers.EMPTY_REQUEST_PROPERTY, Boolean.TRUE);
        }

        try {
            greeter.greetMe("test");
            fail("The server does not accept any request");
        } catch (WebServiceException ex) {
            // expected, only the number of requests matters
        }
    }
}
