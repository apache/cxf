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

package org.apache.cxf.common.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;


public class UrlUtilsTest {

    @Test
    public void testUrlDecode() {
        assertEquals("+ ", UrlUtils.urlDecode("%2B+"));
    }

    @Test
    public void testUrlDecodeSingleCharMultipleEscapes() {
        String s = "ß";
        String encoded = UrlUtils.urlEncode(s);
        assertEquals(s, UrlUtils.urlDecode(encoded));
    }

    @Test
    public void testUrlDecodeReserved() {
        assertEquals("!$&'()*,;=", UrlUtils.urlDecode("!$&'()*,;="));
    }

    @Test
    public void testUrlDecodeIncompleteEscapePatterns() {

        try {
            UrlUtils.urlDecode("%");
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().startsWith("Invalid URL encoding"));
        }

        try {
            UrlUtils.urlDecode("a%%%%");
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().startsWith("Invalid URL encoding"));
        }

        try {
            UrlUtils.urlDecode("a%2B%");
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().startsWith("Invalid URL encoding"));
        }

        try {
            UrlUtils.urlDecode("%2");
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().startsWith("Invalid URL encoding"));
        }
    }

    @Test
    public void testUrlDecodeInvalidEscapePattern() {
        try {
            UrlUtils.urlDecode("%2$");
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().startsWith("Invalid URL encoding"));
        }
    }

    @Test
    public void testPathDecode() {
        assertEquals("+++", UrlUtils.pathDecode("+%2B+"));
    }

    @Test
    public void testNormalizePath() {
        assertEquals("/", UrlUtils.normalizePath("/"));
        assertEquals("/", UrlUtils.normalizePath(""));
        assertEquals("/a/b", UrlUtils.normalizePath("//a/./b"));
        assertEquals("/a/b/", UrlUtils.normalizePath("/a//b//"));
        assertEquals("/a/b", UrlUtils.normalizePath("a/b"));
        assertNull(UrlUtils.normalizePath(null));
        assertNull(UrlUtils.normalizePath("/a/../b"));
        assertNull(UrlUtils.normalizePath(".."));
        assertNull(UrlUtils.normalizePath("/a\\b"));
        assertNull(UrlUtils.normalizePath("/a\0b"));
    }

    @Test
    public void testNormalizeRawPath() {
        // safe paths are returned unchanged
        assertEquals("/", UrlUtils.normalizeRawPath("/"));
        assertEquals("", UrlUtils.normalizeRawPath(""));
        assertEquals("/a/b", UrlUtils.normalizeRawPath("/a/b"));
        assertEquals("//a//b/", UrlUtils.normalizeRawPath("//a//b/"));
        assertEquals("/a;v=1/b;x=y", UrlUtils.normalizeRawPath("/a;v=1/b;x=y"));
        assertEquals("/a/b?c=d", UrlUtils.normalizeRawPath("/a/b?c=d"));
        assertEquals("/a%20b/c%2Fd", UrlUtils.normalizeRawPath("/a%20b/c%2Fd"));
        assertEquals("/a/...", UrlUtils.normalizeRawPath("/a/..."));
        assertEquals("/a/.b/c.", UrlUtils.normalizeRawPath("/a/.b/c."));
        assertEquals("/a/b%3Bc", UrlUtils.normalizeRawPath("/a/b%3Bc"));
        assertEquals("/a/..b%3B..", UrlUtils.normalizeRawPath("/a/..b%3B.."));
        // the query string is not checked
        assertEquals("/a?p=../b&q=%5C%00", UrlUtils.normalizeRawPath("/a?p=../b&q=%5C%00"));

        assertNull(UrlUtils.normalizeRawPath(null));
        assertNull(UrlUtils.normalizeRawPath("/a/./b"));
        assertNull(UrlUtils.normalizeRawPath("/a/../b"));
        assertNull(UrlUtils.normalizeRawPath(".."));
        assertNull(UrlUtils.normalizeRawPath("/a/.."));
        assertNull(UrlUtils.normalizeRawPath("/a/..?b=c"));
        assertNull(UrlUtils.normalizeRawPath("/a/%2e%2e/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/%2E%2e/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/.%2E/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/%2e/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/..;x=y/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/%2e%2e;x=y/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/..%3Bx/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/%2e%2e%3bx/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/.%3Bx/b"));
        assertNull(UrlUtils.normalizeRawPath("/a/..%3B"));
        assertNull(UrlUtils.normalizeRawPath("/a/..%3Bx;y=z/b"));
        assertNull(UrlUtils.normalizeRawPath("/a\\b"));
        assertNull(UrlUtils.normalizeRawPath("/a%5cb"));
        assertNull(UrlUtils.normalizeRawPath("/a%5Cb"));
        assertNull(UrlUtils.normalizeRawPath("/a\0b"));
        assertNull(UrlUtils.normalizeRawPath("/a%00b"));
    }
}
