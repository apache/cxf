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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.apache.cxf.Bus;
import org.apache.cxf.bus.extension.ExtensionManagerBus;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transport.http.Headers;
import org.apache.cxf.ws.addressing.EndpointReferenceType;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import static org.junit.Assert.assertEquals;

/**
 * Checks the headers that are sent, with and without the {@link Headers#ADD_HEADERS_PROPERTY} property.
 */
@RunWith(Parameterized.class)
public class AsyncHTTPConduitHeadersTest {
    private final Class<? extends HTTPConduit> conduitClass;
    private final Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private Bus bus;
    private AsyncHTTPConduitFactory factory;

    public AsyncHTTPConduitHeadersTest(Class<? extends HTTPConduit> conduitClass) {
        this.conduitClass = conduitClass;
    }

    @Parameterized.Parameters(name = "{0}")
    public static List<Class<? extends HTTPConduit>> conduits() {
        return Arrays.asList(AsyncHTTPConduit.class, URLConnectionAsyncHTTPConduit.class);
    }

    @Before
    public void setUp() {
        bus = new ExtensionManagerBus();
        factory = new AsyncHTTPConduitFactory(bus);
        headers.put("X-Custom", Arrays.asList("a", "b"));
        headers.put("Authorization", Collections.singletonList("Basic dGVzdDp0ZXN0"));
    }

    @After
    public void tearDown() {
        factory.shutdown();
        bus.shutdown(true);
    }

    @Test
    public void testHeadersAreAdded() throws Exception {
        headers.put("Cookie", Arrays.asList("c=1", "d=2"));

        final Map<String, List<String>> sent = send(true);

        assertEquals(Arrays.asList("a", "b"), sent.get("X-Custom"));
        assertEquals(headers.get("Authorization"), sent.get("Authorization"));
        assertEquals(headers.get("Cookie"), sent.get("Cookie"));
    }

    @Test
    public void testHeadersAreSet() throws Exception {
        headers.put("Cookie", Arrays.asList("c=1", "d=2"));

        final Map<String, List<String>> sent = send(false);

        assertEquals(Collections.singletonList("a,b"), sent.get("X-Custom"));
        assertEquals(headers.get("Authorization"), sent.get("Authorization"));
        assertEquals(headers.get("Cookie"), sent.get("Cookie"));
    }

    @Test
    public void testHostAndContentLength() throws Exception {
        headers.put("Host", Collections.singletonList("example.org"));
        // computed from the body
        headers.put("Content-Length", Collections.singletonList("1000"));

        final Map<String, List<String>> sent = send(true);

        assertEquals(headers.get("Host"), sent.get("Host"));
        assertEquals(Collections.singletonList("4"), sent.get("Content-Length"));
    }

    /**
     * Sends a request, and returns the headers that the server has received.
     */
    private Map<String, List<String>> send(boolean addHeaders) throws Exception {
        try (ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            final CompletableFuture<Map<String, List<String>>> received =
                CompletableFuture.supplyAsync(() -> receive(server));

            final EndpointInfo endpointInfo = new EndpointInfo();
            endpointInfo.setAddress("http://localhost:" + server.getLocalPort() + "/test");
            final HTTPConduit conduit = conduitClass
                .getConstructor(Bus.class, EndpointInfo.class, EndpointReferenceType.class,
                    AsyncHTTPConduitFactory.class)
                .newInstance(bus, endpointInfo, null, factory);
            conduit.finalizeConfig();
            conduit.getClient().setAllowChunking(false);
            conduit.setMessageObserver(message -> { });

            final Message message = new MessageImpl();
            message.setExchange(new ExchangeImpl());
            message.getExchange().put(Bus.class, bus);
            message.getExchange().setSynchronous(true);
            message.getExchange().setOutMessage(message);
            message.put(AsyncHTTPConduit.USE_ASYNC, "ALWAYS");
            message.put(Headers.ADD_HEADERS_PROPERTY, addHeaders);
            message.put(Message.PROTOCOL_HEADERS, headers);
            conduit.prepare(message);
            try (OutputStream out = message.getContent(OutputStream.class)) {
                out.write("test".getBytes(StandardCharsets.US_ASCII));
            }
            conduit.close();
            return received.get(10, TimeUnit.SECONDS);
        }
    }

    private static Map<String, List<String>> receive(ServerSocket server) {
        final Map<String, List<String>> received = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        try (Socket socket = server.accept();
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))) {
            // the request line
            reader.readLine();
            for (String line = reader.readLine(); line != null && !line.isEmpty(); line = reader.readLine()) {
                final int colon = line.indexOf(':');
                received.computeIfAbsent(line.substring(0, colon), name -> new ArrayList<>())
                    .add(line.substring(colon + 1).trim());
            }
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                .getBytes(StandardCharsets.US_ASCII));
            return received;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
