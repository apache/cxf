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

package org.apache.cxf.transport.http.netty.client;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import jakarta.xml.ws.BindingProvider;
import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.hello_world_soap_http.Greeter;
import org.apache.hello_world_soap_http.SOAPService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertThrows;

/**
 * Checks that a call fails straight away, and not once the connection (30s) or receive (60s) timeout
 * has expired, when the connection fails before the response has been received (CXF-9126).
 */
public class NettyHttpConduitFailFastTest {
    private static final String TOO_LONG_RESPONSE = "HTTP/1.1 200 OK\r\nContent-Type: text/xml\r\n"
        + "Content-Length: 100000000\r\n\r\n<";

    private Bus bus;
    private ServerSocket server;
    private Greeter greeter;
    // sent once a request has been received, before closing the connection
    private volatile String response = "";
    private volatile boolean keepOpen;

    @Before
    public void setUp() throws Exception {
        bus = BusFactory.newInstance().createBus();
        BusFactory.setThreadDefaultBus(bus);
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        final Thread thread = new Thread(this::serve, "fail-fast-server");
        thread.setDaemon(true);
        thread.start();
        greeter = new SOAPService(getClass().getResource("/wsdl/hello_world.wsdl")).getSoapPort();
        useScheme("http");
        requestContext().put(NettyHttpConduit.USE_ASYNC, "ALWAYS");
    }

    @After
    public void tearDown() throws Exception {
        server.close();
        ((java.io.Closeable) greeter).close();
        bus.shutdown(true);
        BusFactory.setThreadDefaultBus(null);
    }

    @Test(timeout = 15000)
    public void testConnectionClosedWithoutResponse() throws Exception {
        assertThrows(Exception.class, () -> greeter.greetMe("test"));
    }

    @Test(timeout = 15000)
    public void testConnectionClosedWithoutResponseAsync() throws Exception {
        assertThrows(ExecutionException.class, () -> greeter.greetMeAsync("test").get());
    }

    @Test(timeout = 15000)
    public void testTooLongResponse() throws Exception {
        response = TOO_LONG_RESPONSE;
        keepOpen = true;
        assertThrows(Exception.class, () -> greeter.greetMe("test"));
    }

    @Test(timeout = 15000)
    public void testTlsHandshakeFailure() throws Exception {
        useScheme("https");
        assertThrows(Exception.class, () -> greeter.greetMe("test"));
    }

    @Test(timeout = 15000)
    public void testTlsHandshakeFailureWithHttp2() throws Exception {
        useScheme("https");
        requestContext().put(NettyHttpConduit.ENABLE_HTTP2, true);
        assertThrows(Exception.class, () -> greeter.greetMe("test"));
    }

    @Test(timeout = 15000)
    public void testInvalidTlsHandshakeWithHttp2() throws Exception {
        // not a TLS server
        response = "HTTP/1.1 400 Bad Request\r\n\r\n";
        keepOpen = true;
        useScheme("https");
        requestContext().put(NettyHttpConduit.ENABLE_HTTP2, true);
        assertThrows(Exception.class, () -> greeter.greetMe("test"));
    }

    private void useScheme(String scheme) {
        requestContext().put(BindingProvider.ENDPOINT_ADDRESS_PROPERTY,
            scheme + "://localhost:" + server.getLocalPort() + "/test");
        if ("https".equals(scheme)) {
            ((NettyHttpConduit) ClientProxy.getClient(greeter).getConduit())
                .setTlsClientParameters(new TLSClientParameters());
        }
    }

    private Map<String, Object> requestContext() {
        return ((BindingProvider) greeter).getRequestContext();
    }

    private void serve() {
        try {
            while (true) {
                final Socket socket = server.accept();
                final InputStream in = socket.getInputStream();
                if (in.read(new byte[8192]) != -1) {
                    socket.getOutputStream().write(response.getBytes(StandardCharsets.US_ASCII));
                }
                if (!keepOpen) {
                    socket.close();
                }
            }
        } catch (IOException ex) {
            // the server socket has been closed
        }
    }
}
