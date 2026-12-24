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

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Simple tests of the name manager.
 */
public class BasicNameManagerTest {

    @Test
    public void testPrefixGeneration() {
        BasicNameManager manager = new BasicNameManager();
        String jsp = manager.transformURI("http://ThisIsA.Test");
        assertEquals("ThisIsA_Test", jsp);
        jsp = manager.transformURI("uri:george.bill:fred");
        assertEquals("george_bill_fred", jsp);
    }

    @Test
    public void testNameToken() {
        assertEquals("ThisIsA_Test", JavascriptUtils.javaScriptNameToken("ThisIsA_Test"));
        assertEquals("$caf\u00e9", JavascriptUtils.javaScriptNameToken("$caf\u00e9"));
        assertEquals("a_b_c_d", JavascriptUtils.javaScriptNameToken("a.b-c\u2028d"));
        assertEquals("_1a", JavascriptUtils.javaScriptNameToken("1a"));
        assertEquals("a____", JavascriptUtils.javaScriptNameToken("a(){\u0000"));
    }

    @Test
    public void testEscapeString() {
        assertEquals("http://a/b?c=\"d\"", JavascriptUtils.escapeString("http://a/b?c=\"d\""));
        assertEquals("\\\\\\'\\u000a\\u000d\\u2028\\u2029", JavascriptUtils.escapeString("\\'\n\r\u2028\u2029"));
        assertEquals("'\\\"", JavascriptUtils.escapeString("'\"", '"'));
    }

    @Test
    public void testDefaultValueLiteral() {
        for (String number : new String[] {"0", "-12", "+1.50", ".5", "1e10", "NaN"}) {
            assertEquals(number, JavascriptUtils.defaultValueLiteral(number));
        }
        assertEquals("'1d'", JavascriptUtils.defaultValueLiteral("1d"));
        assertEquals("''", JavascriptUtils.defaultValueLiteral(""));
        assertEquals("'it\\'s'", JavascriptUtils.defaultValueLiteral("it's"));
    }

}