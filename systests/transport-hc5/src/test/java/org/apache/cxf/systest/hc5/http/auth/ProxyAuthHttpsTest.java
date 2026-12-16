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
package org.apache.cxf.systest.hc5.http.auth;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.WebServiceException;
import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.configuration.security.ProxyAuthorizationPolicy;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.testutil.common.AbstractBusClientServerTestBase;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transport.http.HTTPException;
import org.apache.cxf.transport.http.asyncclient.hc5.AsyncHTTPConduit;
import org.apache.cxf.transport.https.InsecureTrustManager;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.apache.hello_world.Greeter;
import org.apache.hello_world.services.SOAPService;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * The async HC5 conduit calls an HTTPS endpoint through a proxy that requires Basic authentication
 * on the CONNECT request.
 */
public class ProxyAuthHttpsTest extends AbstractBusClientServerTestBase {
    static final String PROXY_PORT = allocatePort(ProxyAuthHttpsTest.class);

    private static final String PROXY_USER = "proxy-user";
    private static final String PROXY_PASSWORD = "proxy-password";
    private static final String PROXY_AUTHORIZATION = "Basic " + Base64.getEncoder()
        .encodeToString((PROXY_USER + ":" + PROXY_PASSWORD).getBytes(StandardCharsets.UTF_8));

    private static TunnelingProxy proxy;

    private Bus clientBus;

    @BeforeClass
    public static void startServers() throws Exception {
        assertTrue("Server failed to launch", launchServer(ProxyAuthHttpsServer.class, true));
        proxy = new TunnelingProxy(Integer.parseInt(PROXY_PORT), PROXY_AUTHORIZATION);
    }

    @AfterClass
    public static void stopServers() throws Exception {
        if (proxy != null) {
            proxy.close();
            proxy = null;
        }
        stopAllServers();
    }

    @Before
    public void setUp() {
        Assume.assumeFalse("Skipped in forceURLConnection mode",
            Boolean.getBoolean("org.apache.cxf.transport.http.forceURLConnection"));
        proxy.connectAuthorizations.clear();
    }

    @After
    public void tearDown() {
        if (clientBus != null) {
            clientBus.shutdown(true);
            clientBus = null;
        }
    }

    @Test(timeout = 30_000)
    public void testHttpsThroughProxyWithBasicAuth() throws Exception {
        Greeter greeter = createGreeter(PROXY_USER, PROXY_PASSWORD, null, false);

        assertEquals("Hello Kitty", greeter.greetMe("Kitty"));
        assertFalse("The proxy got no CONNECT request", proxy.connectAuthorizations.isEmpty());
        assertEquals("The first CONNECT request has to carry the proxy credentials",
            PROXY_AUTHORIZATION, proxy.connectAuthorizations.get(0));
    }

    @Test(timeout = 30_000)
    public void testHttpsThroughProxyWithWrongCredentials() throws Exception {
        Greeter greeter = createGreeter(PROXY_USER, "wrong-password", "Basic", false);

        try {
            greeter.greetMe("Kitty");
            fail("Expected HTTPException(407) for invalid proxy credentials");
        } catch (WebServiceException e) {
            if (!(e.getCause() instanceof HTTPException)) {
                throw e;
            }
            assertEquals(407, ((HTTPException)e.getCause()).getResponseCode());
        }
    }

    @Test(timeout = 30_000)
    public void testNonBasicProxyCredentialsAreNotSentPreemptively() throws Exception {
        Greeter greeter = createGreeter(PROXY_USER, PROXY_PASSWORD, "Digest", false);

        assertEquals("Hello Kitty", greeter.greetMe("Kitty"));
        assertTrue("The proxy got " + proxy.connectAuthorizations,
            proxy.connectAuthorizations.size() >= 2);
        assertNull(proxy.connectAuthorizations.get(0));
        assertEquals(PROXY_AUTHORIZATION,
            proxy.connectAuthorizations.get(proxy.connectAuthorizations.size() - 1));
    }

    @Test(timeout = 30_000)
    public void testProxyAuthorizationForNonProxyHost() throws Exception {
        Greeter greeter = createGreeter(PROXY_USER, PROXY_PASSWORD, null, true);

        assertEquals("Hello Kitty", greeter.greetMe("Kitty"));
        assertEquals(Collections.emptyList(), proxy.connectAuthorizations);
    }

    private Greeter createGreeter(String user, String password, String authorizationType,
                                  boolean bypassProxy) {
        // A bus per test, so that pooled connections are not reused across tests
        clientBus = BusFactory.newInstance().createBus();
        BusFactory.setThreadDefaultBus(clientBus);

        SOAPService service = new SOAPService();
        Greeter greeter = service.getHttpsPort();
        BindingProvider bp = (BindingProvider)greeter;
        bp.getRequestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY, ProxyAuthHttpsServer.ADDRESS);
        bp.getRequestContext().put(AsyncHTTPConduit.USE_ASYNC, Boolean.TRUE);

        HTTPConduit conduit = (HTTPConduit)ClientProxy.getClient(greeter).getConduit();

        TLSClientParameters tlsParams = new TLSClientParameters();
        tlsParams.setTrustManagers(InsecureTrustManager.getNoOpX509ExtendedTrustManagers());
        tlsParams.setDisableCNCheck(true);
        conduit.setTlsClientParameters(tlsParams);

        HTTPClientPolicy policy = new HTTPClientPolicy();
        policy.setConnectionTimeout(10_000L);
        policy.setReceiveTimeout(10_000L);
        policy.setProxyServer("localhost");
        policy.setProxyServerPort(Integer.parseInt(PROXY_PORT));
        if (bypassProxy) {
            policy.setNonProxyHosts("localhost");
        }
        conduit.setClient(policy);

        ProxyAuthorizationPolicy proxyAuth = new ProxyAuthorizationPolicy();
        proxyAuth.setUserName(user);
        proxyAuth.setPassword(password);
        proxyAuth.setAuthorizationType(authorizationType);
        conduit.setProxyAuthorization(proxyAuth);

        return greeter;
    }

    /**
     * CONNECT-only proxy that requires Basic. Records the Proxy-Authorization of every CONNECT, null if absent.
     */
    private static final class TunnelingProxy implements Closeable {
        final List<String> connectAuthorizations = new CopyOnWriteArrayList<>();

        private final ServerSocket serverSocket;
        private final String expectedAuthorization;
        private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();

        TunnelingProxy(int port, String expectedAuthorization) throws IOException {
            this.serverSocket = new ServerSocket(port, 50, InetAddress.getLoopbackAddress());
            this.expectedAuthorization = expectedAuthorization;
            startDaemon(this::acceptConnections);
        }

        private void acceptConnections() {
            while (!serverSocket.isClosed()) {
                try {
                    final Socket client = serverSocket.accept();
                    sockets.add(client);
                    startDaemon(() -> handle(client));
                } catch (IOException e) {
                    // the proxy is closed
                }
            }
        }

        private void handle(Socket client) {
            try {
                InputStream in = client.getInputStream();
                OutputStream out = client.getOutputStream();
                List<String> head;
                while ((head = readHead(in)) != null) {
                    String[] requestLine = head.get(0).split(" ");
                    if (!"CONNECT".equals(requestLine[0])) {
                        write(out, "HTTP/1.1 405 Method Not Allowed\r\n"
                            + "Content-Length: 0\r\nConnection: close\r\n\r\n");
                        break;
                    }
                    String authorization = getHeader(head, "Proxy-Authorization");
                    connectAuthorizations.add(authorization);
                    if (!expectedAuthorization.equals(authorization)) {
                        write(out, "HTTP/1.1 407 Proxy Authentication Required\r\n"
                            + "Proxy-Authenticate: Basic realm=\"test\"\r\n"
                            + "Content-Length: 0\r\n\r\n");
                        continue;
                    }
                    String authority = requestLine[1];
                    int colon = authority.lastIndexOf(':');
                    Socket target = new Socket(authority.substring(0, colon),
                        Integer.parseInt(authority.substring(colon + 1)));
                    sockets.add(target);
                    write(out, "HTTP/1.1 200 Connection established\r\n\r\n");
                    startDaemon(() -> pipe(target, client));
                    pipe(client, target);
                    return;
                }
            } catch (IOException e) {
                // the client closed the connection
            }
            closeQuietly(client);
        }

        private static List<String> readHead(InputStream in) throws IOException {
            StringBuilder head = new StringBuilder();
            int b;
            while ((b = in.read()) != -1) {
                head.append((char)b);
                int length = head.length();
                if (length >= 4 && "\r\n\r\n".contentEquals(head.subSequence(length - 4, length))) {
                    return Arrays.asList(head.substring(0, length - 4).split("\r\n"));
                }
            }
            return null;
        }

        private static String getHeader(List<String> head, String name) {
            for (String line : head.subList(1, head.size())) {
                int colon = line.indexOf(':');
                if (colon > 0 && name.equalsIgnoreCase(line.substring(0, colon).trim())) {
                    return line.substring(colon + 1).trim();
                }
            }
            return null;
        }

        private static void write(OutputStream out, String response) throws IOException {
            out.write(response.getBytes(StandardCharsets.US_ASCII));
            out.flush();
        }

        private static void pipe(Socket from, Socket to) {
            try {
                from.getInputStream().transferTo(to.getOutputStream());
            } catch (IOException e) {
                // one side of the tunnel is closed
            } finally {
                closeQuietly(from);
                closeQuietly(to);
            }
        }

        private static void startDaemon(Runnable task) {
            Thread thread = new Thread(task, "proxy-auth-https-test-proxy");
            thread.setDaemon(true);
            thread.start();
        }

        private static void closeQuietly(Closeable closeable) {
            try {
                closeable.close();
            } catch (IOException e) {
                // ignore
            }
        }

        @Override
        public void close() {
            closeQuietly(serverSocket);
            sockets.forEach(TunnelingProxy::closeQuietly);
        }
    }
}
