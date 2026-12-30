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

package org.apache.cxf.transport.http.netty.server;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.handler.codec.TooLongFrameException;
import io.netty.handler.codec.http.DefaultFullHttpRequest;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpUtil;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.ImmediateEventExecutor;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Checks that NettyHttpServletHandler releases the request it receives, whatever
 * the request processing does with the request input stream (CXF-9126).
 */
public class NettyHttpServletHandlerTest {
    private static final String BODY = "<hello>world</hello>";

    @Test
    public void testRequestReleasedWhenInputStreamNotRead() throws Exception {
        NettyHttpContextHandler contextHandler = new NettyHttpContextHandler("/test");
        contextHandler.addNettyHttpHandler(new NettyHttpHandler(null, false) {
            @Override
            public void handle(String target, HttpServletRequest request, HttpServletResponse response) {
                response.setStatus(HttpServletResponse.SC_OK);
            }
        });

        FullHttpRequest request = newRequest("/test");
        assertResponse(contextHandler, request, HttpResponseStatus.OK);
        assertEquals(0, request.refCnt());
    }

    @Test
    public void testRequestReleasedWhenInputStreamReadAndClosedTwice() throws Exception {
        NettyHttpContextHandler contextHandler = new NettyHttpContextHandler("/test");
        contextHandler.addNettyHttpHandler(new NettyHttpHandler(null, false) {
            @Override
            public void handle(String target, HttpServletRequest request, HttpServletResponse response)
                throws IOException {
                try (InputStream in = request.getInputStream()) {
                    assertEquals(BODY, new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
                // closing again must not over-release the request content
                request.getInputStream().close();
                response.setStatus(HttpServletResponse.SC_OK);
            }
        });

        FullHttpRequest request = newRequest("/test");
        assertResponse(contextHandler, request, HttpResponseStatus.OK);
        assertEquals(0, request.refCnt());
    }

    @Test
    public void testRequestReleasedWhenNoContextHandlerFound() throws Exception {
        FullHttpRequest request = newRequest("/unknown");
        process(null, request);
        assertEquals(0, request.refCnt());
    }

    @Test
    public void testRequestReleasedWhenProcessingFails() throws Exception {
        NettyHttpContextHandler contextHandler = mock(NettyHttpContextHandler.class);
        when(contextHandler.getContextPath()).thenReturn("/test");
        doAnswer(invocation -> {
            throw new IllegalStateException("processing failed");
        }).when(contextHandler).handle(anyString(), any(), any());

        FullHttpRequest request = newRequest("/test");
        process(contextHandler, request);
        assertEquals(0, request.refCnt());
    }

    @Test
    public void testResponseCannotBeWrittenOnceSent() throws Exception {
        final AtomicReference<OutputStream> responseStream = new AtomicReference<>();
        NettyHttpContextHandler contextHandler = new NettyHttpContextHandler("/test");
        contextHandler.addNettyHttpHandler(new NettyHttpHandler(null, false) {
            @Override
            public void handle(String target, HttpServletRequest request, HttpServletResponse response)
                throws IOException {
                response.setStatus(HttpServletResponse.SC_OK);
                response.getOutputStream().write(BODY.getBytes(StandardCharsets.UTF_8));
                // keep the stream, as an asynchronous response would
                responseStream.set(response.getOutputStream());
            }
        });

        EmbeddedChannel channel = newChannel(contextHandler);
        channel.writeInbound(newRequest("/test"));
        FullHttpResponse response = channel.readOutbound();
        assertNotNull(response);
        assertEquals(BODY, response.content().toString(StandardCharsets.UTF_8));
        ReferenceCountUtil.release(response);

        // the response has been sent (and its buffer released): writing to it must fail
        assertThrows(IOException.class, () -> responseStream.get().write('x'));
        channel.finishAndReleaseAll();
    }

    @Test
    public void testErrorIsSentWhenProcessingFails() throws Exception {
        assertErrorIsSent(new IllegalStateException("processing failed"), HttpResponseStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    public void testErrorIsSentWhenProcessingFailsWithIllegalArgument() throws Exception {
        // for instance, a JAX-RS AsyncResponse is not supported
        assertErrorIsSent(new IllegalArgumentException("not supported"), HttpResponseStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    public void testErrorIsSentWhenFrameIsTooLong() throws Exception {
        assertErrorIsSent(new TooLongFrameException("too long"), HttpResponseStatus.BAD_REQUEST);
    }

    private static void assertErrorIsSent(Exception failure, HttpResponseStatus expectedStatus) {
        EmbeddedChannel channel = newChannel(null);
        // no channelReadComplete() event, which would flush the response
        channel.pipeline().fireExceptionCaught(failure);

        FullHttpResponse response = channel.readOutbound();
        assertNotNull(response);
        assertEquals(expectedStatus, response.status());
        assertEquals(response.content().readableBytes(), HttpUtil.getContentLength(response));
        assertFalse(HttpUtil.isKeepAlive(response));
        ReferenceCountUtil.release(response);

        // closed once the response has been sent
        assertFalse(channel.isOpen());
        channel.finishAndReleaseAll();
    }

    private static EmbeddedChannel newChannel(NettyHttpContextHandler contextHandler) {
        NettyHttpServletPipelineFactory pipelineFactory = mock(NettyHttpServletPipelineFactory.class);
        when(pipelineFactory.getAllChannels())
            .thenReturn(new DefaultChannelGroup(ImmediateEventExecutor.INSTANCE));
        when(pipelineFactory.getNettyHttpHandler(anyString())).thenReturn(contextHandler);
        return new EmbeddedChannel(new NettyHttpServletHandler(pipelineFactory));
    }

    private static FullHttpRequest newRequest(String uri) {
        ByteBuf content = Unpooled.copiedBuffer(BODY, StandardCharsets.UTF_8);
        return new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.POST, uri, content);
    }

    private static void assertResponse(NettyHttpContextHandler contextHandler, FullHttpRequest request,
                                       HttpResponseStatus expectedStatus) {
        process(contextHandler, request, expectedStatus);
    }

    private static void process(NettyHttpContextHandler contextHandler, FullHttpRequest request) {
        // failure path: the error response is checked by assertErrorIsSent()
        process(contextHandler, request, null);
    }

    private static void process(NettyHttpContextHandler contextHandler, FullHttpRequest request,
                                HttpResponseStatus expectedStatus) {
        EmbeddedChannel channel = newChannel(contextHandler);
        try {
            channel.writeInbound(request);
            if (expectedStatus == null) {
                return;
            }
            FullHttpResponse response = channel.readOutbound();
            assertNotNull(response);
            try {
                assertEquals(expectedStatus, response.status());
            } finally {
                ReferenceCountUtil.release(response);
            }
        } finally {
            channel.finishAndReleaseAll();
        }
    }
}
