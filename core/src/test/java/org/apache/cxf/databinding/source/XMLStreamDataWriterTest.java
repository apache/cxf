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

import javax.xml.XMLConstants;
import javax.xml.stream.XMLStreamWriter;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

import org.w3c.dom.Document;

import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.staxutils.StaxUtils;

import org.junit.Test;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class XMLStreamDataWriterTest {

    private static final String SCHEMA =
        "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\" targetNamespace=\"urn:test\""
        + " xmlns=\"urn:test\" elementFormDefault=\"qualified\">"
        + "<xs:element name=\"op\"><xs:complexType><xs:sequence>"
        + "<xs:element name=\"wrapper\"><xs:complexType><xs:sequence>"
        + "<xs:element name=\"data\" type=\"xs:base64Binary\"/>"
        + "</xs:sequence></xs:complexType></xs:element>"
        + "<xs:element name=\"other\" type=\"xs:string\" minOccurs=\"0\"/>"
        + "</xs:sequence></xs:complexType></xs:element>"
        + "</xs:schema>";

    private static final String XOP_INCLUDE =
        "<xop:Include xmlns:xop=\"http://www.w3.org/2004/08/xop/include\" href=\"cid:attachment\"/>";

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
    public void testSimpleTypeWithOtherChildElementIsRejected() throws Exception {
        String payload = "<op xmlns=\"urn:test\"><wrapper><data><foo/></data></wrapper></op>";
        try {
            write(payload);
            fail("Expected a validation failure");
        } catch (Fault expected) {
            // a child element that isn't an xop:Include is still a validation error
        }
    }

    private static String write(String payload) throws Exception {
        Schema schema = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
            .newSchema(new StreamSource(new StringReader(SCHEMA)));
        Document doc = StaxUtils.read(new StringReader(payload));

        XMLStreamDataWriter dataWriter = new XMLStreamDataWriter();
        dataWriter.setSchema(schema);
        StringWriter out = new StringWriter();
        XMLStreamWriter writer = StaxUtils.createXMLStreamWriter(out);
        dataWriter.write(doc, writer);
        writer.flush();
        return out.toString();
    }
}
