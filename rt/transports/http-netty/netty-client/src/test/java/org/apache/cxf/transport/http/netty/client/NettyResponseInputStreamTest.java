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

import java.nio.charset.StandardCharsets;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Checks that NettyResponseInputStream releases the response exactly once (CXF-9126).
 */
public class NettyResponseInputStreamTest {
    private static final String BODY = "<hello>world</hello>";

    @Test
    public void testReleasedOnceWhenClosed() throws Exception {
        final FullHttpResponse response = newResponse();
        final NettyResponseInputStream in = new NettyResponseInputStream(response);

        assertEquals(BODY, new String(in.readAllBytes(), StandardCharsets.UTF_8));
        assertEquals(1, response.refCnt());

        in.close();
        assertEquals(0, response.refCnt());
        // closing again must not release the response again
        in.close();
        in.release();
        assertEquals(0, response.refCnt());
    }

    @Test
    public void testAtEndOnceReleased() throws Exception {
        final FullHttpResponse response = newResponse();
        final NettyResponseInputStream in = new NettyResponseInputStream(response);
        assertEquals('<', in.read());

        // the conduit discards the response before it has been fully read
        in.release();
        assertEquals(0, response.refCnt());
        assertEquals(-1, in.read());
        assertEquals(-1, in.read(new byte[8], 0, 8));
        assertEquals(0, in.available());
        in.close();
        assertEquals(0, response.refCnt());
    }

    private static FullHttpResponse newResponse() {
        return new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK,
            Unpooled.copiedBuffer(BODY, StandardCharsets.UTF_8));
    }
}
