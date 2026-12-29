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

import java.io.OutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.Headers;
import org.apache.cxf.transport.http.netty.client.NettyHttpConduit.NettyWrappedOutputStream;

import io.netty.handler.codec.http.HttpHeaders;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/**
 * Checks the headers of the request, with and without the {@link Headers#ADD_HEADERS_PROPERTY} property.
 */
public class NettyHttpConduitHeadersTest {
    private final Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private Bus bus;

    @Before
    public void setUp() {
        bus = BusFactory.newInstance().createBus();
        headers.put("X-Custom", Arrays.asList("a", "b"));
        headers.put("Authorization", Collections.singletonList("Basic dGVzdDp0ZXN0"));
        headers.put("Cookie", Arrays.asList("c=1", "d=2"));
    }

    @After
    public void tearDown() {
        bus.shutdown(true);
    }

    @Test
    public void testHeadersAreAdded() throws Exception {
        final HttpHeaders sent = sendHeaders(true);

        assertEquals(Arrays.asList("a", "b"), sent.getAll("X-Custom"));
        assertEquals(headers.get("Authorization"), sent.getAll("Authorization"));
        assertEquals(headers.get("Cookie"), sent.getAll("Cookie"));
    }

    @Test
    public void testHeadersAreSet() throws Exception {
        final HttpHeaders sent = sendHeaders(false);

        assertEquals(Collections.singletonList("a,b"), sent.getAll("X-Custom"));
        assertEquals(headers.get("Authorization"), sent.getAll("Authorization"));
        assertEquals(headers.get("Cookie"), sent.getAll("Cookie"));
    }

    @Test
    public void testDefaultHeadersAreReplaced() throws Exception {
        headers.put("Host", Collections.singletonList("example.org"));
        headers.put("Connection", Collections.singletonList("close"));
        // computed by the conduit, once the body is known
        headers.put("Content-Length", Collections.singletonList("1000"));

        final HttpHeaders sent = sendHeaders(true);

        assertEquals(headers.get("Host"), sent.getAll("Host"));
        assertEquals(headers.get("Connection"), sent.getAll("Connection"));
        assertFalse(sent.contains("Content-Length"));
    }

    private HttpHeaders sendHeaders(boolean addHeaders) throws Exception {
        final EndpointInfo endpointInfo = new EndpointInfo();
        endpointInfo.setAddress("http://localhost:9/test");
        final NettyHttpConduit conduit =
            (NettyHttpConduit) new NettyHttpConduitFactory().createConduit(bus, endpointInfo, null);
        conduit.finalizeConfig();

        final Message message = new MessageImpl();
        message.setExchange(new ExchangeImpl());
        message.put(NettyHttpConduit.USE_ASYNC, Boolean.TRUE);
        message.put(Headers.ADD_HEADERS_PROPERTY, addHeaders);
        message.put(Message.PROTOCOL_HEADERS, headers);
        // sets up the request, without connecting yet
        conduit.prepare(message);
        final NettyWrappedOutputStream out = (NettyWrappedOutputStream) message.getContent(OutputStream.class);
        out.setProtocolHeaders();
        return out.entity.getRequest().headers();
    }
}
