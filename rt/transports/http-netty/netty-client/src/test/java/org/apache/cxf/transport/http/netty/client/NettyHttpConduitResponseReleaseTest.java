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
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.netty.client.NettyHttpConduit.NettyWrappedOutputStream;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * Checks that the conduit releases a received response exactly once, whether it is read or
 * discarded (CXF-9126).
 */
public class NettyHttpConduitResponseReleaseTest {
    private static final String ADDRESS = "http://localhost:9/test";
    private static final String BODY = "<hello>world</hello>";

    private static Bus bus;
    private NettyWrappedOutputStream out;
    private Exchange exchange;

    @BeforeClass
    public static void createBus() {
        bus = BusFactory.newInstance().createBus();
    }

    @AfterClass
    public static void shutdownBus() {
        bus.shutdown(true);
    }

    @Before
    public void setUp() throws Exception {
        final EndpointInfo ei = new EndpointInfo();
        ei.setAddress(ADDRESS);
        // the factory also sets up the event loop group, shut down with the bus
        final NettyHttpConduit conduit = (NettyHttpConduit) new NettyHttpConduitFactory().createConduit(bus, ei, null);
        conduit.finalizeConfig();

        final Message message = new MessageImpl();
        exchange = new ExchangeImpl();
        exchange.setOutMessage(message);
        message.setExchange(exchange);
        message.put(NettyHttpConduit.USE_ASYNC, Boolean.TRUE);
        // sets up the request (without connecting yet) and the conduit's output stream
        conduit.prepare(message);
        out = (NettyWrappedOutputStream) message.getContent(OutputStream.class);
    }

    @Test
    public void testReleasedOnceWhenRead() throws Exception {
        final FullHttpResponse response = newResponse();
        out.setHttpResponse(response);

        final InputStream in = out.getInputStream();
        final InputStream other = out.getInputStream();
        assertEquals(BODY, new String(in.readAllBytes(), StandardCharsets.UTF_8));
        in.close();
        assertEquals(0, response.refCnt());

        // closing the stream of another getInputStream() call, or discarding the response
        // afterwards, must not release it again (IllegalReferenceCountException)
        other.close();
        out.closeInputStream();
        assertEquals(0, response.refCnt());
    }

    @Test
    public void testReleasedWhenDiscarded() throws Exception {
        // a one-way, 202 or partial response, or an authentication challenge before a retry
        final FullHttpResponse response = newResponse();
        out.setHttpResponse(response);

        out.closeInputStream();
        assertEquals(0, response.refCnt());
        out.closeInputStream();
        assertEquals(0, response.refCnt());

        // a discarded response cannot be read any more
        assertThrows(IOException.class, out::getInputStream);
    }

    @Test
    public void testReleasedOnNewConnection() throws Exception {
        // a redirect (or an authentication challenge) followed by a retransmit
        final FullHttpResponse response = newResponse();
        out.setHttpResponse(response);

        out.setupNewConnection("http://localhost:9/other");
        assertEquals(0, response.refCnt());
    }

    @Test
    public void testPreviousResponseReleasedWhenReplaced() throws Exception {
        final FullHttpResponse first = newResponse();
        final FullHttpResponse second = newResponse();
        out.setHttpResponse(first);
        out.setHttpResponse(second);
        assertEquals(0, first.refCnt());
        assertEquals(1, second.refCnt());

        out.getInputStream().close();
        assertEquals(0, second.refCnt());
    }

    @Test(timeout = 10000)
    public void testEarlyResponseIsProcessedAsynchronously() throws Exception {
        final CountDownLatch processed = captureProcessing();
        final FullHttpResponse response = newResponse();
        // received before the conduit has started to wait for it
        out.setHttpResponse(response);
        out.handleResponseAsync();
        processed.await();
        out.closeInputStream();
    }

    @Test(timeout = 10000)
    public void testEarlyFailureIsProcessedAsynchronously() throws Exception {
        final CountDownLatch processed = captureProcessing();
        out.setException(new IOException("test"));
        out.handleResponseAsync();
        processed.await();
    }

    /**
     * Captures the processing of the response, without running it.
     */
    private CountDownLatch captureProcessing() {
        final CountDownLatch processed = new CountDownLatch(1);
        exchange.put(Executor.class, task -> processed.countDown());
        exchange.put(Bus.class, bus);
        return processed;
    }

    private static FullHttpResponse newResponse() {
        return new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK,
            Unpooled.copiedBuffer(BODY, StandardCharsets.UTF_8));
    }
}
