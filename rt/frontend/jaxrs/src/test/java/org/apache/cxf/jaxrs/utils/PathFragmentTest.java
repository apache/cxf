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

package org.apache.cxf.jaxrs.utils;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PathFragmentTest {

    @Test
    public void testPreservesPathSeparators() {
        for (String value : new String[] {"", "abc", "/", "/mcp", "/a/b/c", "//a/b/"}) {
            assertEquals(value, new PathFragment(value).getPath());
        }
    }

    @Test
    public void testStripsMatrixParametersPerSegment() {
        assertEquals("a", new PathFragment("a;x=1;y=2").getPath());
        assertEquals("a/b", new PathFragment("a;x=1/b").getPath());
        assertEquals("/a/b", new PathFragment("/a;x=1/b;y=2").getPath());
        assertEquals("/a//b/", new PathFragment("/a;x=1/;flag/b;/").getPath());
    }

    @Test
    public void testEncodedDelimiters() {
        assertEquals("/a%3Bb/c%2Fd", new PathFragment("/a%3Bb;x=1%2F2/c%2Fd;y=2").getPath());
    }
}
