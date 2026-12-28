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

package org.apache.cxf.systest.http.auth;


import java.net.HttpURLConnection;
import java.net.URL;

import javax.xml.namespace.QName;

import jakarta.xml.ws.BindingProvider;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.configuration.security.ProxyAuthorizationPolicy;
import org.apache.cxf.ext.logging.LoggingInInterceptor;
import org.apache.cxf.ext.logging.LoggingOutInterceptor;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.testutil.common.AbstractBusClientServerTestBase;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transport.http.Headers;
import org.apache.cxf.transport.http.asyncclient.AsyncHTTPConduit;
import org.apache.cxf.transport.http.asyncclient.CXFHttpRequest;
import org.apache.cxf.transport.https.InsecureTrustManager;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.apache.hello_world.Greeter;
import org.apache.hello_world.services.SOAPService;
import org.apache.http.conn.ssl.NoopHostnameVerifier;
import org.littleshoot.proxy.HttpProxyServer;
import org.littleshoot.proxy.ProxyAuthenticator;
import org.littleshoot.proxy.impl.DefaultHttpProxyServer;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.apache.cxf.systest.IsAsyncHttpConduit.isInstanceOfAsyncHttpConduit;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class ProxyAuthTest extends AbstractBusClientServerTestBase {
    private static final String PROXY_PORT = allocatePort(ProxyAuthTest.class);
    private static HttpProxyServer proxy;

    private final QName serviceName =
        new QName("http://apache.org/hello_world", "SOAPService");
    private final QName mortimerQ =
        new QName("http://apache.org/hello_world", "Mortimer");

    @BeforeClass
    public static void startServer() throws Exception {
        launchServer(ProxyHttpsServer.class, true);
        createStaticBus();

        proxy = DefaultHttpProxyServer.bootstrap()
            .withPort(Integer.parseInt(PROXY_PORT))
            .withProxyAuthenticator(new ProxyAuthenticator() {
                @Override
                public boolean authenticate(String userName, String password) {
                    return "password".equals(password) && "CXF".equals(userName);
                }
                @Override
                public String getRealm() {
                    return null;
                }
            })
            .start();
    }

    @AfterClass
    public static void stopProxy() {
        proxy.stop();
        proxy = null;
    }

    @Test
    public void testWithProxyAuth() throws Exception {
        final Greeter mortimer = setupClient(false, false);
        final String answer = mortimer.sayHi();
        assertEquals("Unexpected answer: " + answer, "Hi", answer);
    }

    @Test
    public void testWithNoProxy() throws Exception {
        final Greeter mortimer = setupClient(false, false, true);
        final String answer = mortimer.sayHi();
        assertEquals("Unexpected answer: " + answer, "Hi", answer);
    }

    @Test
    public void testAsyncProxyAuth() throws Exception {
        final Greeter mortimer = setupClient(true, false);
        final String answer = mortimer.sayHi();
        assertEquals("Unexpected answer: " + answer, "Hi", answer);
    }

    @Test
    public void testAsyncNoProxy() throws Exception {
        final Greeter mortimer = setupClient(true, false, true);
        final String answer = mortimer.sayHi();
        assertEquals("Unexpected answer: " + answer, "Hi", answer);
    }

    @Test
    public void testAsyncHttpsWithProxyAuth() throws Exception {
        final Greeter mortimer = setupClient(true, true);
        final String answer = mortimer.sayHi();
        assertEquals("Unexpected answer: " + answer, "Hi", answer);
    }

    @Test
    public void testAsyncHttpsWithNoProxy() throws Exception {
        final Greeter mortimer = setupClient(true, true, true);
        final String answer = mortimer.sayHi();
        assertEquals("Unexpected answer: " + answer, "Hi", answer);
    }

    @Test
    public void testHttpsWithProxyAuth() throws Exception {
        final Greeter mortimer = setupClient(false, true);
        final String answer = mortimer.sayHi();
        assertEquals("Unexpected answer: " + answer, "Hi", answer);
    }

    @Test
    public void testHttpsWithNoProxy() throws Exception {
        final Greeter mortimer = setupClient(false, true, true);
        final String answer = mortimer.sayHi();
        assertEquals("Unexpected answer: " + answer, "Hi", answer);
    }

    private Greeter setupClient(boolean async, boolean https) throws Exception {
        return setupClient(async, https, false);
    }

    private Greeter setupClient(boolean async, boolean https, boolean noproxy) throws Exception {
        URL wsdl = getClass().getResource("../greeting.wsdl");
        assertNotNull("WSDL is null", wsdl);

        SOAPService service = new SOAPService(wsdl, serviceName);
        assertNotNull("Service is null", service);

        Greeter mortimer = service.getPort(mortimerQ, Greeter.class);
        assertNotNull("Port is null", mortimer);

        BindingProvider bp = (BindingProvider)mortimer;
        ClientProxy.getClient(mortimer).getInInterceptors().add(new LoggingInInterceptor());
        ClientProxy.getClient(mortimer).getOutInterceptors().add(new LoggingOutInterceptor());
        if (https) {
            bp.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY,
                "https://localhost:" + ProxyHttpsServer.HTTPS_PORT + "/proxyauth/greeter");
        } else {
            bp.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY,
                "http://localhost:" + ProxyHttpsServer.HTTP_PORT + "/proxyauth/greeter");
        }
        HTTPConduit cond = (HTTPConduit)ClientProxy.getClient(mortimer).getConduit();
        HTTPClientPolicy client = new HTTPClientPolicy();
        client.setConnectionTimeout(600000);
        client.setReceiveTimeout(600000);
        cond.setClient(client);

        final ProxyAuthorizationPolicy proxyAuthorizationPolicy = new ProxyAuthorizationPolicy();
        proxyAuthorizationPolicy.setUserName("CXF");
        proxyAuthorizationPolicy.setPassword("password");
        cond.setProxyAuthorization(proxyAuthorizationPolicy);
        if (!noproxy) {
            client.setProxyServer("localhost");
            client.setProxyServerPort(Integer.parseInt(PROXY_PORT));
        }

        if (https) {
            TLSClientParameters params = cond.getTlsClientParameters();

            if (params == null)  {
                params = new TLSClientParameters();
                cond.setTlsClientParameters(params);
            }

            // Create TrustManager instance which trusts all clients and servers
            params.setTrustManagers(InsecureTrustManager.getNoOpX509ExtendedTrustManagers());
            params.setHostnameVerifier(NoopHostnameVerifier.INSTANCE);
            params.setDisableCNCheck(true);
        }

        if (async) {
            assertThat("Not an async conduit", cond, isInstanceOfAsyncHttpConduit());
            bp.getRequestContext().put(AsyncHTTPConduit.USE_ASYNC, Boolean.TRUE);
            client.setAutoRedirect(true);
        } 
        ClientProxy.getClient(mortimer)
            .getOutInterceptors()
            .add(new AbstractPhaseInterceptor<Message>(Phase.POST_LOGICAL_ENDING) {
                public void handleMessage(Message message) throws Fault {
                    if (https) {
                        final CXFHttpRequest entity = message.get(CXFHttpRequest.class);
                        if (entity != null && entity.containsHeader("Proxy-Authorization")) {
                            throw new RuntimeException("Should not have Proxy-Authorization");
                        } else if (entity == null) {
                            final HttpURLConnection connection = 
                                (HttpURLConnection) message.get(Headers.KEY_HTTP_CONNECTION);
                            if (connection != null) {
                                connection.disconnect();
                                // This check will pass most of the time even if the header is present, 
                                // since HttpURLConnection filters out authorization headers.
                                if (connection.getRequestProperty("Proxy-Authorization") != null) {
                                    throw new RuntimeException("Should not have Proxy-Authorization");
                                }
                            }
                        }
                    }
                }
            });
        client.setAllowChunking(false);
        return mortimer;
    }
}

