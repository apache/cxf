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

package org.apache.cxf.ws.addressing;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.xml.namespace.QName;
import javax.xml.validation.Schema;

import org.w3c.dom.Document;

import org.apache.cxf.resource.URIResolver;
import org.apache.cxf.service.model.SchemaInfo;
import org.apache.cxf.service.model.ServiceInfo;
import org.apache.cxf.staxutils.StaxUtils;
import org.apache.ws.commons.schema.XmlSchema;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class EndpointReferenceUtilsTest {
    private static final String NAMESPACE = "urn:test:endpoint:reference:utils";
    private static final String MEMORY_SYSTEM_ID = "memory:/schema.xsd";
    private static final String ALLOWED_SCHEMES_PROPERTY = "org.apache.cxf.resource.uriresolver.allowedSchemes";

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void testGetSchemaCanOpenSourceUriAllowedByDefaultSchemes() throws Exception {
        try (LocalHttpProbeServer probeServer = new LocalHttpProbeServer()) {
            String sourceUri = "http://127.0.0.1:" + probeServer.getPort() + "/schema.xsd";
            ServiceInfo serviceInfo = createServiceInfo(sourceUri);

            Schema schema = EndpointReferenceUtils.getSchema(serviceInfo, null);
            assertNotNull(schema);

            probeServer.awaitCompletion();
            assertTrue("Default allowed schemes should permit opening sourceURI", probeServer.wasConnected());
        }
    }

    @Test
    public void testGetSchemaDoesNotOpenDisallowedFtpSourceUri() throws Exception {
        try (LocalHttpProbeServer probeServer = new LocalHttpProbeServer()) {
            String sourceUri = "ftp://127.0.0.1:" + probeServer.getPort() + "/schema.xsd";

            assertFalse("ftp scheme should be disallowed by default",
                URIResolver.getAllowedSchemes().contains("ftp"));

            ServiceInfo serviceInfo = createServiceInfo(sourceUri);
            Schema schema = EndpointReferenceUtils.getSchema(serviceInfo, null);
            assertNotNull(schema);

            probeServer.awaitCompletion();
            assertFalse("Disallowed sourceURI should not be opened", probeServer.wasConnected());
        }
    }

    @Test
    public void testGetSchemaDoesNotResolveDtdFromSourceUri() throws Exception {
        try (LocalHttpProbeServer probeServer = new LocalHttpProbeServer()) {
            File xsd = writeSchemaWithExternalDtd("source.xsd", NAMESPACE, probeServer.getPort());
            ServiceInfo serviceInfo = createServiceInfo(xsd.toURI().toString());

            Schema schema = EndpointReferenceUtils.getSchema(serviceInfo, null);

            probeServer.awaitCompletion();
            assertFalse("External DTD of the sourceURI document should not be loaded", probeServer.wasConnected());
            assertNotNull(schema);
        }
    }

    @Test
    public void testGetSchemaDoesNotResolveDtdFromImportedSchema() throws Exception {
        try (LocalHttpProbeServer probeServer = new LocalHttpProbeServer()) {
            String importedNamespace = "urn:test:endpoint:reference:utils:imported";
            File importedXsd = writeSchemaWithExternalDtd("imported.xsd", importedNamespace, probeServer.getPort());

            String schemaText =
                "<xsd:schema xmlns:xsd='http://www.w3.org/2001/XMLSchema' "
                + "targetNamespace='" + NAMESPACE + "' elementFormDefault='qualified'>"
                + "<xsd:import namespace='" + importedNamespace + "' "
                + "schemaLocation='" + importedXsd.toURI().toString() + "'/>"
                + "<xsd:element name='value' type='xsd:string'/>"
                + "</xsd:schema>";
            Document doc = StaxUtils.read(new ByteArrayInputStream(schemaText.getBytes(StandardCharsets.UTF_8)));

            // Only the SchemaInfo element carries the import, so it is resolved by getSchema itself
            ServiceInfo serviceInfo = createServiceInfo(MEMORY_SYSTEM_ID);
            serviceInfo.getSchemas().iterator().next().setElement(doc.getDocumentElement());

            Schema schema = EndpointReferenceUtils.getSchema(serviceInfo, null);

            probeServer.awaitCompletion();
            assertFalse("External DTD of an imported schema should not be loaded", probeServer.wasConnected());
            assertNotNull(schema);
        }
    }

    @Test
    public void testGetSchemaDoesNotFetchArchiveImportWithDisallowedInnerScheme() throws Exception {
        try (LocalHttpProbeServer probeServer = new LocalHttpProbeServer()) {
            // "jar" is an allowed scheme, but "ftp" is not, so the archive must not be fetched
            ServiceInfo serviceInfo = createServiceInfoWithImport(
                "jar:ftp://127.0.0.1:" + probeServer.getPort() + "/imported.jar!/imported.xsd");

            EndpointReferenceUtils.getSchema(serviceInfo, null);

            probeServer.awaitCompletion();
            assertFalse("Archive with a disallowed inner scheme should not be fetched",
                        probeServer.wasConnected());
        }
    }

    @Test
    public void testGetSchemaFetchesImportWithConfiguredAllowedScheme() throws Exception {
        // The fallback honours the configured allowed schemes, not a fixed rule
        String previous = System.getProperty(ALLOWED_SCHEMES_PROPERTY);
        System.setProperty(ALLOWED_SCHEMES_PROPERTY, "ftp");
        try (LocalHttpProbeServer probeServer = new LocalHttpProbeServer()) {
            ServiceInfo serviceInfo = createServiceInfoWithImport(
                "ftp://127.0.0.1:" + probeServer.getPort() + "/imported.xsd");

            EndpointReferenceUtils.getSchema(serviceInfo, null);

            probeServer.awaitCompletion();
            assertTrue("Import with a configured allowed scheme should be fetched", probeServer.wasConnected());
        } finally {
            if (previous == null) {
                System.clearProperty(ALLOWED_SCHEMES_PROPERTY);
            } else {
                System.setProperty(ALLOWED_SCHEMES_PROPERTY, previous);
            }
        }
    }

    @Test
    public void testMetadataElementWithoutNamespaceIsSkipped() throws Exception {
        EndpointReferenceType ref = createReferenceWithUnqualifiedElement();

        assertNull(EndpointReferenceUtils.getServiceName(ref, null));
        assertNull(EndpointReferenceUtils.getPortName(ref));
        assertNull(EndpointReferenceUtils.getInterfaceName(ref, null));
    }

    @Test
    public void testMetadataAfterElementWithoutNamespaceIsFound() throws Exception {
        QName serviceName = new QName(NAMESPACE, "Service");
        QName interfaceName = new QName(NAMESPACE, "Interface");
        EndpointReferenceType ref = createReferenceWithUnqualifiedElement();
        EndpointReferenceUtils.setServiceAndPortName(ref, serviceName, "Port");
        EndpointReferenceUtils.setInterfaceName(ref, interfaceName);

        assertEquals(serviceName, EndpointReferenceUtils.getServiceName(ref, null));
        assertEquals("Port", EndpointReferenceUtils.getPortName(ref));
        assertEquals(interfaceName, EndpointReferenceUtils.getInterfaceName(ref, null));

        EndpointReferenceUtils.setPortName(ref, "OtherPort");
        assertEquals("OtherPort", EndpointReferenceUtils.getPortName(ref));
    }

    private EndpointReferenceType createReferenceWithUnqualifiedElement() throws Exception {
        String xml = "<ServiceName>Unqualified</ServiceName>";
        Document doc = StaxUtils.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        MetadataType metadata = new MetadataType();
        metadata.getAny().add(doc.getDocumentElement());
        EndpointReferenceType ref = new EndpointReferenceType();
        ref.setMetadata(metadata);
        return ref;
    }

    /**
     * Only the SchemaInfo element carries the import, so it is not loaded into the XmlSchemaCollection
     * and is resolved through the last-resort fallback of the SchemaLSResourceResolver.
     */
    private ServiceInfo createServiceInfoWithImport(String schemaLocation) throws Exception {
        String schemaText =
            "<xsd:schema xmlns:xsd='http://www.w3.org/2001/XMLSchema' "
            + "targetNamespace='" + NAMESPACE + "' elementFormDefault='qualified'>"
            + "<xsd:import namespace='urn:test:endpoint:reference:utils:imported' "
            + "schemaLocation='" + schemaLocation + "'/>"
            + "<xsd:element name='value' type='xsd:string'/>"
            + "</xsd:schema>";
        Document doc = StaxUtils.read(new ByteArrayInputStream(schemaText.getBytes(StandardCharsets.UTF_8)));

        ServiceInfo serviceInfo = createServiceInfo(MEMORY_SYSTEM_ID);
        serviceInfo.getSchemas().iterator().next().setElement(doc.getDocumentElement());
        return serviceInfo;
    }

    private File writeSchemaWithExternalDtd(String name, String namespace, int port) throws Exception {
        String schemaText =
            "<?xml version='1.0'?>"
            + "<!DOCTYPE xsd:schema SYSTEM 'http://127.0.0.1:" + port + "/evil.dtd'>"
            + "<xsd:schema xmlns:xsd='http://www.w3.org/2001/XMLSchema' "
            + "targetNamespace='" + namespace + "' elementFormDefault='qualified'>"
            + "<xsd:element name='other' type='xsd:string'/>"
            + "</xsd:schema>";
        File file = tempFolder.newFile(name);
        Files.write(file.toPath(), schemaText.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private ServiceInfo createServiceInfo(String sourceUri) throws Exception {
        String namespace = NAMESPACE;
        String schemaText =
            "<xsd:schema xmlns:xsd='http://www.w3.org/2001/XMLSchema' "
            + "targetNamespace='" + namespace + "' elementFormDefault='qualified'>"
            + "<xsd:element name='value' type='xsd:string'/>"
            + "</xsd:schema>";

        Document doc = StaxUtils.read(new ByteArrayInputStream(schemaText.getBytes(StandardCharsets.UTF_8)));

        ServiceInfo serviceInfo = new ServiceInfo();
        XmlSchema xmlSchema = serviceInfo.getXmlSchemaCollection().read(doc.getDocumentElement(), sourceUri);

        SchemaInfo schemaInfo = new SchemaInfo(namespace);
        schemaInfo.setSchema(xmlSchema);
        schemaInfo.setSystemId(MEMORY_SYSTEM_ID);
        serviceInfo.addSchema(schemaInfo);

        return serviceInfo;
    }

    private static final class LocalHttpProbeServer implements AutoCloseable {
        private final ServerSocket serverSocket;
        private final AtomicBoolean connected = new AtomicBoolean();
        private final Thread thread;

        private LocalHttpProbeServer() throws Exception {
            this.serverSocket = new ServerSocket(0);
            this.serverSocket.setSoTimeout(750);
            this.thread = new Thread(this::acceptConnections, "EndpointReferenceUtilsTest-HttpProbe");
            this.thread.setDaemon(true);
            this.thread.start();
        }

        // Answer every connection until none arrives within the accept timeout, so that a second
        // request cannot block the test
        private void acceptConnections() {
            while (true) {
                try (Socket socket = serverSocket.accept()) {
                    connected.set(true);
                    OutputStream out = socket.getOutputStream();
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n"
                        .getBytes(StandardCharsets.US_ASCII));
                    out.flush();
                } catch (Exception ex) {
                    // timeout/no connection is expected for this test
                    return;
                }
            }
        }

        private int getPort() {
            return serverSocket.getLocalPort();
        }

        private boolean wasConnected() {
            return connected.get();
        }

        private void awaitCompletion() throws InterruptedException {
            thread.join(1500);
        }

        @Override
        public void close() throws Exception {
            serverSocket.close();
            awaitCompletion();
        }
    }
}
