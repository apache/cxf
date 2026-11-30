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

package org.apache.cxf.wsdl11;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.wsdl.xml.WSDLLocator;

import org.xml.sax.InputSource;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class AbstractWrapperWSDLLocatorTest {

    @Test
    public void testImportWithDisallowedSchemeRejected() {
        assertRejected("ftp://localhost/a.xsd", "ftp");
    }

    @Test
    public void testImportOfArchiveWithDisallowedLocationRejected() {
        assertRejected("jar:ftp://localhost/a.jar!/a.xsd", "ftp");
    }

    @Test
    public void testImportWithDisallowedSchemeThatIsNotAValidUriRejected() {
        // Previously a location that did not parse as a URI skipped the check
        assertRejected("ftp://localhost/a b.xsd", "ftp");
    }

    @Test
    public void testAllowedImportsResolved() {
        RecordingLocator parent = new RecordingLocator();
        TestLocator locator = new TestLocator(parent);
        locator.getImportInputSource("http://localhost/a.wsdl", "http://localhost/b.xsd");
        locator.getImportInputSource("http://localhost/a.wsdl", "b.xsd");
        locator.getImportInputSource("bundle://1.0:1/a.wsdl", "b.xsd");
        locator.getImportInputSource("file:/tmp/a.wsdl", "jar:file:/tmp/a.jar!/b.xsd");
        assertEquals(4, parent.imports.size());
    }

    private static void assertRejected(String importLocation, String scheme) {
        RecordingLocator parent = new RecordingLocator();
        TestLocator locator = new TestLocator(parent);
        try {
            locator.getImportInputSource("http://localhost/a.wsdl", importLocation);
            fail("Expected the import of " + importLocation + " to be rejected");
        } catch (IllegalArgumentException ex) {
            assertTrue(ex.getMessage(), ex.getMessage().contains("The " + scheme + " URI scheme is not allowed"));
        }
        assertTrue("Rejected import should not reach the parent locator", parent.imports.isEmpty());
    }

    private static final class TestLocator extends AbstractWrapperWSDLLocator {
        TestLocator(WSDLLocator parent) {
            super("http://localhost/a.wsdl", parent);
        }

        @Override
        public InputSource getInputSource() {
            return null;
        }

        @Override
        public InputSource getInputSource(String parentLocation, String importLocation) {
            return null;
        }
    }

    private static final class RecordingLocator implements WSDLLocator {
        private final List<String> imports = new ArrayList<>();

        public InputSource getBaseInputSource() {
            return null;
        }

        public InputSource getImportInputSource(String parentLocation, String importLocation) {
            imports.add(importLocation);
            InputSource source = new InputSource(
                new ByteArrayInputStream("<a/>".getBytes(StandardCharsets.UTF_8)));
            source.setSystemId(importLocation);
            return source;
        }

        public String getBaseURI() {
            return null;
        }

        public String getLatestImportURI() {
            return null;
        }

        public void close() {
            // nothing to close
        }
    }
}
