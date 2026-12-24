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

import java.net.URI;
import java.net.URISyntaxException;

import io.netty.buffer.ByteBufAllocator;
import io.netty.buffer.EmptyByteBuf;
import io.netty.handler.codec.http.HttpRequest;

import org.junit.Assert;
import org.junit.Test;

public class NettyHttpClientRequestTest {

    @Test
    public void testCreateRequest() throws URISyntaxException {

        URI uri = new URI("http://localhost:8080/my%20path");
        NettyHttpClientRequest nettyHttpClientRequest = new NettyHttpClientRequest(uri, "GET", false);
        nettyHttpClientRequest.createRequest(new EmptyByteBuf(ByteBufAllocator.DEFAULT));

        HttpRequest httpRequest = nettyHttpClientRequest.getRequest();
        Assert.assertEquals("/my%20path", httpRequest.uri());
        Assert.assertEquals("/my path", uri.getPath());
    }

    @Test
    public void testCreateRequestWithQueryString() throws URISyntaxException {
        // the query string is sent as is, the fragment isn't
        URI uri = new URI("http://localhost:8080/my%20path?a=1%262&b=x+y%C3%A9&url=http://test/#top");
        NettyHttpClientRequest nettyHttpClientRequest = new NettyHttpClientRequest(uri, "GET", false);
        nettyHttpClientRequest.createRequest(new EmptyByteBuf(ByteBufAllocator.DEFAULT));

        Assert.assertEquals("/my%20path?a=1%262&b=x+y%C3%A9&url=http://test/",
            nettyHttpClientRequest.getRequest().uri());
    }
}
