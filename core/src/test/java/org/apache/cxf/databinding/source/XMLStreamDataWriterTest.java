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
package org.apache.cxf.databinding.source;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.function.Supplier;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLStreamWriter;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.staxutils.StaxUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@RunWith(Parameterized.class)
public class XMLStreamDataWriterTest {

    private static final String SCHEMA =
        "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\" targetNamespace=\"urn:test\""
        + " xmlns=\"urn:test\" elementFormDefault=\"qualified\">"
        // base64Binary with an attribute, as used for MTOM with xmime:contentType
        + "<xs:complexType name=\"base64WithContentType\"><xs:simpleContent>"
        + "<xs:extension base=\"xs:base64Binary\"><xs:attribute name=\"contentType\" type=\"xs:string\"/>"
        + "</xs:extension></xs:simpleContent></xs:complexType>"
        + "<xs:element name=\"op\"><xs:complexType><xs:sequence>"
        + "<xs:element name=\"wrapper\" maxOccurs=\"unbounded\"><xs:complexType><xs:sequence>"
        + "<xs:element name=\"data\" type=\"xs:base64Binary\" minOccurs=\"0\"/>"
        + "<xs:element name=\"mimeData\" type=\"base64WithContentType\" minOccurs=\"0\"/>"
        + "</xs:sequence></xs:complexType></xs:element>"
        + "<xs:element name=\"other\" type=\"xs:string\" minOccurs=\"0\"/>"
        + "</xs:sequence></xs:complexType></xs:element>"
        + "</xs:schema>";

    private static final String XOP_INCLUDE =
        "<xop:Include xmlns:xop=\"http://www.w3.org/2004/08/xop/include\" href=\"cid:attachment\"/>";

    private final Supplier<SchemaFactory> schemaFactory;

    public XMLStreamDataWriterTest(String name, Supplier<SchemaFactory> schemaFactory) {
        this.schemaFactory = schemaFactory;
    }

    // the JDK's built-in validator, and the one found on the classpath (Apache Xerces in these tests)
    @Parameterized.Parameters(name = "{0}")
    public static Collection<Object[]> schemaFactories() {
        Supplier<SchemaFactory> jdk = SchemaFactory::newDefaultInstance;
        Supplier<SchemaFactory> classpath = () -> SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        return Arrays.asList(new Object[][] {{"jdk", jdk}, {"classpath", classpath}});
    }

    @Test
    public void testNestedXopIncludeFollowedByWhitespace() throws Exception {
        // the whitespace text nodes after <wrapper> used to hide the xop:Include found inside it
        String payload = "<op xmlns=\"urn:test\">\n  <wrapper>\n    <data>" + XOP_INCLUDE + "</data>\n"
            + "  </wrapper>\n</op>";
        assertTrue(write(payload).contains("Include"));
    }

    @Test
    public void testNestedXopIncludeFollowedBySiblingElement() throws Exception {
        String payload = "<op xmlns=\"urn:test\"><wrapper><data>" + XOP_INCLUDE + "</data></wrapper>"
            + "<other>x</other></op>";
        assertTrue(write(payload).contains("Include"));
    }

    @Test
    public void testPrefixedElementWithXopInclude() throws Exception {
        // the validator reports the element as 't:data'
        String payload = "<t:op xmlns:t=\"urn:test\"><t:wrapper><t:data>" + XOP_INCLUDE + "</t:data>"
            + "</t:wrapper></t:op>";
        assertTrue(write(payload).contains("Include"));
    }

    @Test
    public void testSimpleContentWithAttributeAndXopInclude() throws Exception {
        // reported as cvc-complex-type.2.2 rather than cvc-type.3.1.2
        String payload = "<op xmlns=\"urn:test\"><wrapper><mimeData contentType=\"image/png\">" + XOP_INCLUDE
            + "</mimeData></wrapper></op>";
        assertTrue(write(payload).contains("Include"));
    }

    @Test
    public void testXopIncludeWithNonEnglishLocale() throws Exception {
        Locale original = Locale.getDefault();
        // the JDK's validator translates the error messages, except for the error code
        Locale.setDefault(Locale.GERMAN);
        try {
            String payload = "<op xmlns=\"urn:test\"><wrapper><data>" + XOP_INCLUDE + "</data></wrapper></op>";
            assertTrue(write(payload).contains("Include"));
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    public void testXopIncludeInStreamSource() throws Exception {
        String payload = "<op xmlns=\"urn:test\"><wrapper><data>" + XOP_INCLUDE + "</data></wrapper></op>";
        assertTrue(write(new StreamSource(new StringReader(payload))).contains("Include"));
    }

    @Test
    public void testSimpleTypeWithOtherChildElementIsRejected() throws Exception {
        // a child element that isn't an xop:Include is still a validation error
        assertRejected("<op xmlns=\"urn:test\"><wrapper><data><foo/></data></wrapper></op>");
    }

    @Test
    public void testXopIncludeElsewhereDoesNotExcuseInvalidElement() throws Exception {
        // only the element that failed validation is checked, not every element with the same name
        assertRejected("<op xmlns=\"urn:test\"><wrapper><data>" + XOP_INCLUDE + "</data></wrapper>"
            + "<wrapper><data><foo/></data></wrapper></op>");
    }

    @Test
    public void testXopIncludeWithOtherChildElementIsRejected() throws Exception {
        assertRejected("<op xmlns=\"urn:test\"><wrapper><data>" + XOP_INCLUDE + "<foo/></data></wrapper></op>");
    }

    @Test
    public void testXopIncludeWithTextIsRejected() throws Exception {
        // XOP requires the xop:Include to be the element's only content
        assertRejected("<op xmlns=\"urn:test\"><wrapper><data>QUJD" + XOP_INCLUDE + "</data></wrapper></op>");
    }

    private void assertRejected(String payload) throws Exception {
        try {
            write(payload);
            fail("Expected a validation failure");
        } catch (Fault expected) {
            // expected
        }
    }

    private String write(String payload) throws Exception {
        return write(StaxUtils.read(new StringReader(payload)));
    }

    private String write(Object payload) throws Exception {
        Schema schema = schemaFactory.get().newSchema(new StreamSource(new StringReader(SCHEMA)));

        XMLStreamDataWriter dataWriter = new XMLStreamDataWriter();
        dataWriter.setSchema(schema);
        StringWriter out = new StringWriter();
        XMLStreamWriter writer = StaxUtils.createXMLStreamWriter(out);
        dataWriter.write(payload, writer);
        writer.flush();
        return out.toString();
    }
}
