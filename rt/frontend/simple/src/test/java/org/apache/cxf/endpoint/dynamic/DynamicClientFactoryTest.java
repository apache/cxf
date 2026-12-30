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
package org.apache.cxf.endpoint.dynamic;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DynamicClientFactoryTest {

    @Test
    public void testUnicodeEscapesNeutralizedInComments() {
        String src = "/**\n * Doc *\\u002f static { evil(); } /* x\n */\n"
            + "public class A { // line \\u000a evil();\n"
            + "    String s = \"\\u00e9 \\\\ */\";\n"
            + "    char c = '\\u00e9';\n"
            + "    char q = '\\'';\n"
            + "    /* block \\u002a/ */ int x;\n"
            + "}\n";
        String expected = "/**\n * Doc *&#92;u002f static { evil(); } /* x\n */\n"
            + "public class A { // line &#92;u000a evil();\n"
            + "    String s = \"\\u00e9 \\\\ */\";\n"
            + "    char c = '\\u00e9';\n"
            + "    char q = '\\'';\n"
            + "    /* block &#92;u002a/ */ int x;\n"
            + "}\n";
        assertEquals(expected, DynamicClientFactory.neutralizeCommentUnicodeEscapes(src));
    }

    @Test
    public void testMarkdownCommentNeutralized() {
        String src = "/// Doc *\\u002f evil();\npublic class A { }\n";
        assertEquals("/// Doc *&#92;u002f evil();\npublic class A { }\n",
                     DynamicClientFactory.neutralizeCommentUnicodeEscapes(src));
    }

    @Test
    public void testTextBlockUnchanged() {
        String block = "String t = \"\"\"\n  /* \\u00e9 \" \\\"\"\" // \n\"\"\";\n";
        String src = block + "/* \\u002f */\n";
        assertEquals(block + "/* &#92;u002f */\n", DynamicClientFactory.neutralizeCommentUnicodeEscapes(src));
    }

    @Test
    public void testSourceWithoutCommentsUnchanged() {
        String src = "public class A { String s = \"\\u00e9\"; char c = '\\u00e9'; }";
        assertEquals(src, DynamicClientFactory.neutralizeCommentUnicodeEscapes(src));
    }
}
