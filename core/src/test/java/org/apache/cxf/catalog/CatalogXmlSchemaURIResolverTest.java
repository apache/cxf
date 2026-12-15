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
import java.lang.reflect.Field;

import org.xml.sax.InputSource;

import org.apache.cxf.Bus;
import org.apache.cxf.transport.TransportURIResolver;
import org.apache.ws.commons.schema.XmlSchemaException;

import org.junit.Test;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class CatalogXmlSchemaURIResolverTest {

    @Test
    public void testResolveEntityClosesStreamOnReadFailure() throws Exception {
        final FailingInputStream failing = new FailingInputStream();
        CatalogXmlSchemaURIResolver resolver = new CatalogXmlSchemaURIResolver(mock(Bus.class));
        Field field = CatalogXmlSchemaURIResolver.class.getDeclaredField("resolver");
        field.setAccessible(true);
        field.set(resolver, new TransportURIResolver(mock(Bus.class)) {
            @Override
            public InputSource resolve(String curUri, String baseUri) {
                return new InputSource(failing);
            }
        });

        XmlSchemaException ex = assertThrows(XmlSchemaException.class,
            () -> resolver.resolveEntity(null, "http://example.com/failing.xsd", null));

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
