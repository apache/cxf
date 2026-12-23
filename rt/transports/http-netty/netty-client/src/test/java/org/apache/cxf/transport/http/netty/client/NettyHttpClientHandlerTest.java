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
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.timeout.ReadTimeoutException;

import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Checks that the handler reports failures to the waiting request, and copes with a response, or a
 * read timeout, that no request is waiting for (CXF-9126).
 */
public class NettyHttpClientHandlerTest {
    private final EmbeddedChannel channel = new EmbeddedChannel(new NettyHttpClientHandler());
    private final AtomicReference<HttpResponse> received = new AtomicReference<>();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();

    @After
    public void tearDown() {
        channel.finishAndReleaseAll();
    }

    @Test
    public void testResponseIsHandedOver() throws Exception {
        sendRequest();

        final FullHttpResponse response = newResponse(HttpResponseStatus.OK);
        channel.writeInbound(response);

        assertSame(response, received.get());
        // the receiver of the response has to release it
        assertEquals(1, response.refCnt());
        response.release();
    }

    @Test
    public void testUnexpectedResponseIsReleased() throws Exception {
        final FullHttpResponse response = newResponse(HttpResponseStatus.REQUEST_TIMEOUT);
        channel.writeInbound(response);

        assertEquals(0, response.refCnt());
        assertFalse(channel.isOpen());
    }

    @Test
    public void testReadTimeoutIsReported() throws Exception {
        sendRequest();

        channel.pipeline().fireExceptionCaught(ReadTimeoutException.INSTANCE);

        assertTrue(failure.get() instanceof IOException);
        assertSame(ReadTimeoutException.INSTANCE, failure.get().getCause());
    }

    @Test
    public void testReadTimeoutWithoutRequestClosesTheChannel() throws Exception {
        channel.pipeline().fireExceptionCaught(ReadTimeoutException.INSTANCE);

        assertFalse(channel.isOpen());
    }

    @Test
    public void testExceptionIsReported() throws Exception {
        sendRequest();

        final IllegalStateException ex = new IllegalStateException("test");
        channel.pipeline().fireExceptionCaught(ex);

        assertTrue(failure.get() instanceof IOException);
        assertSame(ex, failure.get().getCause());
        assertFalse(channel.isOpen());
    }

    @Test
    public void testDecoderExceptionIsUnwrapped() throws Exception {
        sendRequest();

        final IOException ex = new IOException("test");
        channel.pipeline().fireExceptionCaught(new DecoderException(ex));

        assertSame(ex, failure.get());
    }

    @Test
    public void testClosedConnectionIsReported() throws Exception {
        sendRequest();

        channel.close();

        assertTrue(failure.get() instanceof IOException);
    }

    @Test
    public void testClosedConnectionAfterResponseIsNotReported() throws Exception {
        sendRequest();

        final FullHttpResponse response = newResponse(HttpResponseStatus.OK);
        channel.writeInbound(response);

        assertFalse(channel.isOpen());
        assertNull(failure.get());
        response.release();
    }

    private void sendRequest() throws Exception {
        final NettyHttpClientRequest request = new NettyHttpClientRequest(new URI("http://localhost/test"), "GET");
        request.createRequest(Unpooled.EMPTY_BUFFER);
        request.setCxfResponseCallback(new CxfResponseCallBack() {
            @Override
            public void responseReceived(HttpResponse response) {
                received.set(response);
            }

            @Override
            public void error(Throwable ex) {
                failure.set(ex);
            }
        });
        assertTrue(channel.writeOutbound(request));
    }

    private static FullHttpResponse newResponse(HttpResponseStatus status) {
        return new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status,
            Unpooled.copiedBuffer("body", StandardCharsets.UTF_8));
    }
}
