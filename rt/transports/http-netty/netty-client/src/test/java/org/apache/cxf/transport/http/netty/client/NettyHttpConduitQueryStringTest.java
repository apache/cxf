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

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.Address;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Checks that the conduit keeps the query string of the address.
 */
public class NettyHttpConduitQueryStringTest {
    private Bus bus;

    @Before
    public void setUp() {
        bus = BusFactory.newInstance().createBus();
    }

    @After
    public void tearDown() {
        bus.shutdown(true);
    }

    @Test
    public void testQueryString() throws Exception {
        assertRequestUri("http://localhost:9/test?a=1%262&b=2", "http://localhost:9/test?a=1%262&b=2");
    }

    @Test
    public void testQueryStringWithoutPath() throws Exception {
        assertRequestUri("http://localhost:9/?a=1%262&b=2", "http://localhost:9?a=1%262&b=2");
    }

    @Test
    public void testNoPathAndNoQueryString() throws Exception {
        assertRequestUri("http://localhost:9/", "http://localhost:9");
    }

    private void assertRequestUri(String expected, String address) throws Exception {
        final EndpointInfo endpointInfo = new EndpointInfo();
        endpointInfo.setAddress(address);
        final NettyHttpConduit conduit =
            (NettyHttpConduit) new NettyHttpConduitFactory().createConduit(bus, endpointInfo, null);
        final Message message = new MessageImpl();
        message.setExchange(new ExchangeImpl());
        message.put(NettyHttpConduit.USE_ASYNC, "ALWAYS");
        conduit.setupConnection(message, new Address(address), new HTTPClientPolicy());

        assertEquals(expected, message.get(NettyHttpClientRequest.class).getUri().toString());
    }
}
