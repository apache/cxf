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

import java.io.FilterInputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import io.netty.buffer.ByteBufInputStream;
import io.netty.handler.codec.http.HttpContent;
import io.netty.util.ReferenceCountUtil;

/**
 * Reads the content of a received response, without copying it, and releases the response
 * exactly once: when the stream is closed, or when {@link #release()} is called by the conduit
 * because the response is discarded. Once released, the stream behaves as if it were at its end.
 */
final class NettyResponseInputStream extends FilterInputStream {
    private final HttpContent response;
    private final AtomicBoolean released = new AtomicBoolean();

    NettyResponseInputStream(HttpContent response) {
        super(new ByteBufInputStream(response.content(), false));
        this.response = response;
    }

    @Override
    public int read() throws IOException {
        return isReleased() ? -1 : super.read();
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        return isReleased() ? -1 : super.read(b, off, len);
    }

    @Override
    public long skip(long n) throws IOException {
        return isReleased() ? 0 : super.skip(n);
    }

    @Override
    public int available() throws IOException {
        return isReleased() ? 0 : super.available();
    }

    @Override
    public void close() throws IOException {
        try {
            super.close();
        } finally {
            release();
        }
    }

    /**
     * Releases the response, if it has not been released yet.
     */
    void release() {
        if (released.compareAndSet(false, true)) {
            ReferenceCountUtil.release(response);
        }
    }

    boolean isReleased() {
        return released.get();
    }
}
