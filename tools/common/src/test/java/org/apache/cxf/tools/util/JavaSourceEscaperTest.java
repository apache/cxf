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

package org.apache.cxf.tools.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class JavaSourceEscaperTest {

    @Test
    public void testStringLiteralUnchanged() {
        assertNull(JavaSourceEscaper.escapeStringLiteral(null));
        String url = "http://localhost:9000/SoapContext/SoapPort?a=1&b='c'#\u00e9";
        assertSame(url, JavaSourceEscaper.escapeStringLiteral(url));
    }

    @Test
    public void testStringLiteralEscaped() {
        assertEquals("http://x\\\"; Runtime.getRuntime(); String z=\\\"",
                     JavaSourceEscaper.escapeStringLiteral("http://x\"; Runtime.getRuntime(); String z=\""));
        // a backslash-u sequence must not survive as a unicode escape
        assertEquals("http://x\\\\u0022", JavaSourceEscaper.escapeStringLiteral("http://x\\u0022"));
        assertEquals("a\\\\\\nb\\r\\tc\\000d\\177",
                     JavaSourceEscaper.escapeStringLiteral("a\\\nb\r\tc\u0000d\u007f"));
    }

    @Test
    public void testTemplateHelper() {
        assertEquals("", JavaSourceEscaper.INSTANCE.literal(null));
        assertEquals("a\\\"b", JavaSourceEscaper.INSTANCE.literal(new StringBuilder("a\"b")));
    }

    @Test
    public void testJavaDocContent() {
        assertNull(JavaSourceEscaper.escapeJavaDocContent(null));
        assertEquals("a */ b".replace("*/", "*&#47;"), JavaSourceEscaper.escapeJavaDocContent("a */ b"));
        assertEquals("&#92;u002a/", JavaSourceEscaper.escapeJavaDocContent("\\u002a/"));
        assertSame("plain", JavaSourceEscaper.escapeJavaDocContent("plain"));
    }

    @Test
    public void testToIdentifier() {
        assertNull(JavaSourceEscaper.toIdentifier(null));
        assertSame("getBook", JavaSourceEscaper.toIdentifier("getBook"));
        assertEquals("get____static__void_a", JavaSourceEscaper.toIdentifier("get(){}static{}void a"));
        assertEquals("______TRAVERSED", JavaSourceEscaper.toIdentifier("../../TRAVERSED"));
        assertEquals("_1abc", JavaSourceEscaper.toIdentifier("1abc"));
        assertEquals("_class", JavaSourceEscaper.toIdentifier("class"));
        assertEquals("a_b", JavaSourceEscaper.toIdentifier("a\"b"));
        assertEquals("a_b", JavaSourceEscaper.toIdentifier("a\0b"));
    }

    @Test
    public void testToQualifiedName() {
        assertNull(JavaSourceEscaper.toQualifiedName(null));
        assertSame("org.apache.cxf", JavaSourceEscaper.toQualifiedName("org.apache.cxf"));
        assertEquals("org._class.a_b", JavaSourceEscaper.toQualifiedName("org..class.a;b"));
        assertEquals("__._etc", JavaSourceEscaper.toQualifiedName("../../etc"));
    }
}
