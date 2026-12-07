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

package org.apache.cxf.jaxrs.impl;

import jakarta.servlet.ServletOutputStream;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class ServletOutputStreamFilterTest {

    @Test
    public void testFlushIsDelegated() throws Exception {
        ServletOutputStream os = mock(ServletOutputStream.class);
        Message m = createMessage();
        ServletOutputStreamFilter filter = new ServletOutputStreamFilter(os, m);
        assertNull(m.getExchange().get(AbstractHTTPDestination.RESPONSE_COMMITED));

        filter.flush();

        verify(os).flush();
        assertEquals(Boolean.TRUE, m.getExchange().get(AbstractHTTPDestination.RESPONSE_COMMITED));
    }

    @Test
    public void testCloseIsDelegated() throws Exception {
        ServletOutputStream os = mock(ServletOutputStream.class);
        Message m = createMessage();

        new ServletOutputStreamFilter(os, m).close();

        verify(os).close();
        assertEquals(Boolean.TRUE, m.getExchange().get(AbstractHTTPDestination.RESPONSE_COMMITED));
    }

    private static Message createMessage() {
        Message m = new MessageImpl();
        Exchange e = new ExchangeImpl();
        m.setExchange(e);
        e.setInMessage(m);
        return m;
    }
}
