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

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;

import io.netty.buffer.ByteBufOutputStream;
import io.netty.handler.codec.http.HttpContent;

public class NettyServletOutputStream extends ServletOutputStream {

    private ByteBufOutputStream out;

    private boolean flushed;

    // Once the response has been sent, its buffer is released: nothing can be written any more
    private boolean completed;

    public NettyServletOutputStream(HttpContent httpContent) {
        this.out = new ByteBufOutputStream(httpContent.content());
    }

    @Override
    public synchronized void write(int b) throws IOException {
        checkNotCompleted();
        this.out.write(b);
    }

    @Override
    public synchronized void write(byte[] b) throws IOException {
        checkNotCompleted();
        this.out.write(b);
    }

    @Override
    public synchronized void write(byte[] b, int offset, int len) throws IOException {
        checkNotCompleted();
        this.out.write(b, offset, len);
    }

    @Override
    public synchronized void flush() throws IOException {
        if (!completed) {
            out.flush();
            this.flushed = true;
        }
    }

    public synchronized void resetBuffer() {
        if (completed) {
            throw new IllegalStateException("The response has already been sent, its buffer cannot be reset");
        }
        this.out.buffer().clear();
    }

    public boolean isFlushed() {
        return flushed;
    }

    public int getBufferSize() {
        return this.out.buffer().capacity();
    }

    /**
     * Marks the response as complete, just before it is sent. The Netty server does not support
     * asynchronous responses: the response is sent once the request has been processed, and any
     * later write to this stream fails with an IOException (and a later resetBuffer() with an
     * IllegalStateException) instead of using a buffer that has been (or is being) sent and released.
     * Note that a later write through the response's PrintWriter is dropped without an exception:
     * PrintWriter swallows the IOException, and only reports it through checkError().
     */
    public synchronized void complete() {
        this.completed = true;
    }

    public synchronized boolean isCompleted() {
        return completed;
    }

    private void checkNotCompleted() throws IOException {
        if (completed) {
            throw new IOException("The response has already been sent, it cannot be written to any more "
                + "(asynchronous responses are not supported by the Netty server)");
        }
    }

    @Override
    public boolean isReady() {
        throw new IllegalStateException("Method 'isReady' not yet implemented!");

    }

    @Override
    public void setWriteListener(WriteListener writeListener) {
        throw new IllegalStateException("Method 'setWriteListener' not yet implemented!");
    }
}
