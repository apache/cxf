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
package org.apache.cxf.catalog;

import java.io.IOException;
import java.io.InputStream;

import org.apache.cxf.Bus;
import org.apache.cxf.message.Message;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.Conduit;
import org.apache.cxf.transport.ConduitInitiator;
import org.apache.cxf.transport.ConduitInitiatorManager;
import org.apache.ws.commons.schema.XmlSchemaException;

import org.junit.Test;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class CatalogXmlSchemaURIResolverTest {

    @Test
    public void testResolveEntityClosesStreamOnReadFailure() throws Exception {
        final FailingInputStream failing = new FailingInputStream();
        final String location = "test://example.com/failing.xsd";

        Bus bus = mock(Bus.class);
        when(bus.getExtension(OASISCatalogManager.class)).thenReturn(mock(OASISCatalogManager.class));

        ConduitInitiatorManager manager = mock(ConduitInitiatorManager.class);
        ConduitInitiator initiator = mock(ConduitInitiator.class);
        Conduit conduit = mock(Conduit.class);
        when(bus.getExtension(ConduitInitiatorManager.class)).thenReturn(manager);
        when(manager.getConduitInitiatorForUri(location)).thenReturn(initiator);
        when(initiator.getConduit(any(EndpointInfo.class), any(Bus.class))).thenReturn(conduit);
        doAnswer(invocation -> {
            Message message = invocation.getArgument(0);
            message.getExchange().put(InputStream.class, failing);
            return null;
        }).when(conduit).prepare(any(Message.class));

        CatalogXmlSchemaURIResolver resolver = new CatalogXmlSchemaURIResolver(bus);
        XmlSchemaException ex = assertThrows(XmlSchemaException.class,
            () -> resolver.resolveEntity(null, location, null));

        assertTrue(ex.getCause() instanceof IOException);
        assertTrue(failing.isClosed());
    }

    private static final class FailingInputStream extends InputStream {
        private boolean closed;

        @Override
        public int read() throws IOException {
            throw new IOException("read failed");
        }

        @Override
        public void close() {
            closed = true;
        }

        boolean isClosed() {
            return closed;
        }
    }
}
