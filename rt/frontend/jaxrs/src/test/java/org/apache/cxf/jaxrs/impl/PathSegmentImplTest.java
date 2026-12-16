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

package org.apache.cxf.jaxrs.impl;

import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.PathSegment;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PathSegmentImplTest {

    @Test
    public void testPlainPathSegment() {
        PathSegment ps = new PathSegmentImpl("bar");
        assertEquals("bar", ps.getPath());
        assertEquals(0, ps.getMatrixParameters().size());
    }

    @Test
    public void testPathSegmentWithMatrixParams() {
        PathSegment ps = new PathSegmentImpl("bar;a=1;a=2;b=3%202", false);
        assertEquals("bar", ps.getPath());
        MultivaluedMap<String, String> params = ps.getMatrixParameters();
        assertEquals(2, params.size());
        assertEquals(2, params.get("a").size());
        assertEquals("1", params.get("a").get(0));
        assertEquals("2", params.get("a").get(1));
        assertEquals("3%202", params.getFirst("b"));
    }

    @Test
    public void testPathSegmentWithDecodedMatrixParams() {
        PathSegment ps = new PathSegmentImpl("bar%20foo;a=1%202");
        assertEquals("bar foo", ps.getPath());
        MultivaluedMap<String, String> params = ps.getMatrixParameters();
        assertEquals(1, params.size());
        assertEquals(1, params.get("a").size());
        assertEquals("1 2", params.get("a").get(0));
    }

    @Test
    public void testEncodedSemicolonIsNotMatrixDelimiter() {
        // "%3B" is data: decoding must happen after the segment is split on ';'
        PathSegment ps = new PathSegmentImpl("admin%3Bx=1");
        assertEquals("admin;x=1", ps.getPath());
        assertTrue(ps.getMatrixParameters().isEmpty());
    }

    @Test
    public void testEncodedDelimitersInMatrixParams() {
        PathSegment ps = new PathSegmentImpl("bar;a=1%3Bb%3D2;c%3Dd=3");
        assertEquals("bar", ps.getPath());
        MultivaluedMap<String, String> params = ps.getMatrixParameters();
        assertEquals(2, params.size());
        assertEquals("1;b=2", params.getFirst("a"));
        assertEquals("3", params.getFirst("c=d"));
        assertNull(params.get("b"));
    }

    @Test
    public void testEncodedSlashIsKept() {
        PathSegment ps = new PathSegmentImpl("%2Fadmin");
        assertEquals("/admin", ps.getPath());
    }

    @Test
    public void testMatrixParamWithoutValue() {
        PathSegment ps = new PathSegmentImpl("bar%20;a;b=a+b;c+d=1");
        assertEquals("bar ", ps.getPath());
        MultivaluedMap<String, String> params = ps.getMatrixParameters();
        assertEquals(3, params.size());
        assertTrue(params.containsKey("a"));
        assertNull(params.getFirst("a"));
        assertEquals("a+b", params.getFirst("b"));
        assertEquals("1", params.getFirst("c+d"));
    }
}
