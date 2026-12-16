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

package org.apache.cxf.transport.http.netty.server.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.ServletOutputStream;

import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Checks that nothing can be written to a response once it has been completed (CXF-9126).
 */
public class NettyServletOutputStreamTest {

    @Test
    public void testWriteFailsOnceCompleted() throws Exception {
        final FullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
        final NettyServletResponse servletResponse = new NettyServletResponse(response);
        final ServletOutputStream out = servletResponse.getOutputStream();
        out.write("<a/>".getBytes(StandardCharsets.UTF_8));
        servletResponse.complete();

        assertTrue(servletResponse.isCommitted());
        assertThrows(IOException.class, () -> out.write('x'));
        assertThrows(IOException.class, () -> out.write(new byte[] {'x'}));
        assertThrows(IOException.class, () -> out.write(new byte[] {'x'}, 0, 1));
        // flushing a completed response is harmless
        out.flush();

        assertEquals("<a/>", response.content().toString(StandardCharsets.UTF_8));
        response.release();
    }

    @Test
    public void testWriterWritesAreDroppedOnceCompleted() throws Exception {
        final FullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
        final NettyServletResponse servletResponse = new NettyServletResponse(response);
        final PrintWriter writer = servletResponse.getWriter();
        writer.print("<a/>");
        servletResponse.complete();
        assertFalse(writer.checkError());

        // PrintWriter swallows the IOException: the write is dropped and reported by checkError()
        writer.print("x");
        assertTrue(writer.checkError());

        assertEquals("<a/>", response.content().toString(StandardCharsets.UTF_8));
        response.release();
    }

    @Test
    public void testResetBufferFailsOnceCompleted() throws Exception {
        final FullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
        final NettyServletResponse servletResponse = new NettyServletResponse(response);
        final ServletOutputStream out = servletResponse.getOutputStream();
        out.write("<a/>".getBytes(StandardCharsets.UTF_8));
        final NettyServletOutputStream nettyOut = (NettyServletOutputStream) out;
        servletResponse.complete();

        assertThrows(IllegalStateException.class, servletResponse::resetBuffer);
        assertThrows(IllegalStateException.class, servletResponse::reset);
        // even when the response's own committed check is bypassed, the buffer cannot be cleared
        assertThrows(IllegalStateException.class, nettyOut::resetBuffer);

        assertEquals("<a/>", response.content().toString(StandardCharsets.UTF_8));
        response.release();
    }
}
