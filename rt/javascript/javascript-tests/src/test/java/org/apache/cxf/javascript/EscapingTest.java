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

package org.apache.cxf.javascript;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.helpers.IOUtils;
import org.apache.cxf.service.model.ServiceInfo;
import org.apache.cxf.wsdl11.WSDLServiceFactory;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;

/**
 * Values from a contract must stay data in the generated JavaScript.
 */
public class EscapingTest {
    private static final String[] PAYLOADS = {
        // end the statement
        "1; injected = 'yes'; var z=1",
        // end the string, and the function around it
        "x'; } injected = 'yes'; function f() { //",
        // the same for a double quoted string
        "x&quot;); } injected = 'yes'; function f() { //",
        // the same, if the quote is escaped but not the backslash
        "x\\'; } injected = 'yes'; function f() { //",
        // end the comment
        "x&#10;injected = 'yes'; //",
        "x&#x2028;injected = 'yes'; //",
        // no string to end
        "(injected = 'yes')",
        "x() {} injected = 'yes'; function y",
    };

    private static final String CREATE_ALL =
        "for (var name in this) {"
        + " if (/^(?!org_apache_cxf).*_(Item|request|PortType|Port)$/.test(name)) { new this[name](); } }";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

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
    public void testWsdlNamespace() throws Exception {
        checkPayloads("WSDL_NS");
    }

    @Test
    public void testSchemaNamespace() throws Exception {
        checkPayloads("TYPE_NS");
    }

    @Test
    public void testEnumeration() throws Exception {
        checkPayloads("ENUM");
    }

    @Test
    public void testElementDefault() throws Exception {
        checkPayloads("DEFAULT");
    }

    @Test
    public void testAttributeDefault() throws Exception {
        checkPayloads("ATTRIBUTE_DEFAULT");
    }

    @Test
    public void testAttributeFixed() throws Exception {
        checkPayloads("ATTRIBUTE_FIXED");
    }

    @Test
    public void testAttributeName() throws Exception {
        checkPayloads("ATTRIBUTE");
    }

    @Test
    public void testElementName() throws Exception {
        checkPayloads("ELEMENT");
    }

    @Test
    public void testAnyNamespace() throws Exception {
        checkPayloads("ANY_NS");
    }

    @Test
    public void testSoapAction() throws Exception {
        checkPayloads("SOAP_ACTION");
    }

    @Test
    public void testAddress() throws Exception {
        checkPayloads("ADDRESS");
    }

    @Test
    public void testValuesAreKept() throws Exception {
        String value = "http://a/b?c='d'&amp;e=\\&quot;f";
        String expected = "http://a/b?c='d'&e=\\\"f";

        assertEquals(expected, load("ADDRESS", value)
            .rhinoEvaluateConvert("new wsdl_PortType_wsdl_Port().url", String.class));
        assertEquals(expected, load("DEFAULT", value)
            .rhinoEvaluateConvert("new T_Item().getText()", String.class));
        assertEquals(expected, load("ATTRIBUTE_DEFAULT", value)
            .rhinoEvaluateConvert("new T_Item().getKind()", String.class));
        assertEquals(expected, load("ATTRIBUTE_FIXED", value)
            .rhinoEvaluateConvert("new T_Item().getAttribute()", String.class));
    }

    @Test
    public void testNamesWhichAreNotIdentifiers() throws Exception {
        assertEquals("v", load("ELEMENT", "some-item.name")
            .rhinoEvaluateConvert("var r = new T_request(); r.setSome_item_name('v'); r.getSome_item_name()",
                                  String.class));
    }

    private void checkPayloads(String placeholder) throws Exception {
        for (String payload : PAYLOADS) {
            JavascriptTestUtilities utilities = load(placeholder, payload);
            // some of the values are used in the constructors
            utilities.rhinoEvaluate(CREATE_ALL);
            assertEquals(placeholder + ": " + payload, "no",
                         utilities.rhinoEvaluateConvert("injected", String.class));
        }
    }

    /**
     * Generate the JavaScript for the contract with one of its values replaced, and run it.
     */
    private JavascriptTestUtilities load(String placeholder, String value) throws Exception {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("WSDL_NS", "uri:wsdl");
        values.put("TYPE_NS", "uri:types");
        values.put("ENUM", "red");
        values.put("DEFAULT", "text");
        values.put("ATTRIBUTE_DEFAULT", "1");
        values.put("ATTRIBUTE", "attribute");
        values.put("ATTRIBUTE_FIXED", "2");
        values.put("ELEMENT", "element");
        values.put("ANY_NS", "uri:other");
        values.put("SOAP_ACTION", "action");
        values.put("ADDRESS", "http://localhost/service");
        values.put(placeholder, value);

        String wsdl;
        try (InputStream in = getClass().getResourceAsStream("/escaping.wsdl")) {
            wsdl = IOUtils.toString(in, "UTF-8");
        }
        for (Map.Entry<String, String> entry : values.entrySet()) {
            wsdl = wsdl.replace('@' + entry.getKey() + '@', entry.getValue());
        }
        Path file = folder.newFile().toPath();
        Files.write(file, wsdl.getBytes(StandardCharsets.UTF_8));

        ServiceInfo service = new WSDLServiceFactory(bus, file.toUri().toString()).create()
            .getServiceInfos().get(0);
        JavascriptTestUtilities utilities = new JavascriptTestUtilities(getClass());
        utilities.initializeRhino();
        utilities.readResourceIntoRhino("/org/apache/cxf/javascript/cxf-utils.js");
        utilities.readStringIntoRhino("var injected = 'no';", "injected.js");
        utilities.loadJavascriptForService(service);
        return utilities;
    }
}
