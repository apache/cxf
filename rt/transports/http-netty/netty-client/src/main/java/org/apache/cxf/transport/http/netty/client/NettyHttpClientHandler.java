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
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.apache.cxf.common.logging.LogUtils;

import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.http.HttpObject;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.handler.codec.http.LastHttpContent;
import io.netty.util.ReferenceCountUtil;

public class NettyHttpClientHandler extends ChannelDuplexHandler {
    private static final Logger LOG = LogUtils.getL7dLogger(NettyHttpClientHandler.class);

    private final BlockingQueue<NettyHttpClientRequest> sendedQueue =
        new LinkedBlockingDeque<>();

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (msg instanceof HttpObject) {
            if (msg instanceof HttpResponse) {
                // just make sure we can combine the request and response together
                HttpResponse response = (HttpResponse)msg;
                NettyHttpClientRequest request = sendedQueue.poll();
                if (request == null) {
                    // no request is waiting for this response (for instance, the server has sent
                    // an error before the request): nobody will read it, so release it
                    LOG.log(Level.WARNING, "Discarding an unexpected response, no request is waiting for it: {0}",
                        response.status());
                    ReferenceCountUtil.release(msg);
                    ctx.close();
                    return;
                }
                request.setResponse(response);
                // calling the callback here
                request.getCxfResponseCallback().responseReceived(response);
            }
            
            if (msg instanceof LastHttpContent) {
                ctx.close();
            }
        } else {
            super.channelRead(ctx, msg);
        }
    }


    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
        // need to deal with the request
        if (msg instanceof NettyHttpClientRequest) {
            NettyHttpClientRequest request = (NettyHttpClientRequest)msg;
            sendedQueue.put(request);
            ctx.writeAndFlush(request.getRequest(), promise);
        } else {
            super.write(ctx, msg, promise);
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) throws Exception {
        if (!failPendingRequest(toIOException(cause))) {
            // no request is waiting for a response
            LOG.log(Level.FINE, "Closing the connection", cause);
        }
        ctx.close();
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        failPendingRequest(new IOException("The connection was closed before the response was received"));
        super.channelInactive(ctx);
    }

    /**
     * Reports the failure to the request waiting for a response, if there is one: no response will
     * be received any more, it must not wait for the receive timeout.
     */
    private boolean failPendingRequest(IOException ex) {
        final NettyHttpClientRequest request = sendedQueue.poll();
        if (request == null) {
            return false;
        }
        request.getCxfResponseCallback().error(ex);
        return true;
    }

    private static IOException toIOException(Throwable cause) {
        if (cause instanceof DecoderException && cause.getCause() instanceof IOException) {
            // for instance, a TLS failure
            return (IOException)cause.getCause();
        }
        return cause instanceof IOException ? (IOException)cause : new IOException(cause);
    }

    @Override
    public void channelReadComplete(ChannelHandlerContext ctx) throws Exception {
        ctx.flush();
    }
}
