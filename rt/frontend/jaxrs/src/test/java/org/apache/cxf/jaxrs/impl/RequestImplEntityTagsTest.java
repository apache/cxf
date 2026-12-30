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

import java.util.Arrays;
import java.util.Collection;
import java.util.Date;

import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

@RunWith(Parameterized.class)
public class RequestImplEntityTagsTest {

    private final String headerSplit;
    private Message m;
    private MultivaluedMap<String, String> metadata;

    public RequestImplEntityTagsTest(String headerSplit) {
        this.headerSplit = headerSplit;
    }

    @Parameters(name = "header.split={0}")
    public static Collection<String> data() {
        return Arrays.asList(null, "true", "false");
    }

    @Before
    public void setUp() {
        m = new MessageImpl();
        metadata = new MetadataMap<>();
        m.put(Message.PROTOCOL_HEADERS, metadata);
        m.put(Message.HTTP_REQUEST_METHOD, "GET");
        if (headerSplit != null) {
            m.put(HttpHeadersImpl.HEADER_SPLIT_PROPERTY, headerSplit);
        }
    }

    @Test
    public void testIfMatchListOfEtags() {
        metadata.putSingle(HttpHeaders.IF_MATCH, "\"abc\", \"123\",\"x,y\"");
        m.put(Message.HTTP_REQUEST_METHOD, "PUT");

        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("abc")));
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("123")));
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("x,y")));
        assertNull(new RequestImpl(m).evaluatePreconditions(new Date(), new EntityTag("123")));
        assertPreconditionStatus(412, new EntityTag("124"));
        assertPreconditionStatus(412, new EntityTag("x"));
    }

    @Test
    public void testIfMatchListRequiresStrongComparison() {
        metadata.putSingle(HttpHeaders.IF_MATCH, "\"abc\", W/\"123\"");

        assertPreconditionStatus(412, new EntityTag("123"));
        assertPreconditionStatus(412, new EntityTag("123", true));
        assertPreconditionStatus(412, new EntityTag("abc", true));
    }

    @Test
    public void testIfMatchStarInsideList() {
        metadata.putSingle(HttpHeaders.IF_MATCH, "\"abc\", *");

        if ("true".equals(headerSplit)) {
            assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("123")));
        } else {
            assertPreconditionStatus(412, new EntityTag("123"));
        }
    }

    @Test
    public void testIfNoneMatchListOfEtags() {
        metadata.putSingle(HttpHeaders.IF_NONE_MATCH, "\"abc\", W/\"123\",\"x,y\"");

        assertPreconditionStatus(304, new EntityTag("abc"));
        assertPreconditionStatus(304, new EntityTag("123", true));
        assertPreconditionStatus(304, new EntityTag("x,y"));
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("124")));
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("x")));
    }

    @Test
    public void testIfNoneMatchUsesWeakComparison() {
        metadata.putSingle(HttpHeaders.IF_NONE_MATCH, "W/\"123\"");
        assertPreconditionStatus(304, new EntityTag("123"));
        assertPreconditionStatus(304, new EntityTag("123", true));

        metadata.putSingle(HttpHeaders.IF_NONE_MATCH, "\"123\"");
        assertPreconditionStatus(304, new EntityTag("123", true));
    }

    @Test
    public void testIfNoneMatchPut() {
        m.put(Message.HTTP_REQUEST_METHOD, "PUT");
        metadata.putSingle(HttpHeaders.IF_NONE_MATCH, "\"abc\", W/\"123\"");

        assertPreconditionStatus(412, new EntityTag("abc"));
        assertPreconditionStatus(412, new EntityTag("123"));
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("124")));
    }

    @Test
    public void testIfNoneMatchSeveralHeaders() {
        metadata.add(HttpHeaders.IF_NONE_MATCH, "\"abc\"");
        metadata.add(HttpHeaders.IF_NONE_MATCH, "\"123\", \"x,y\"");

        assertPreconditionStatus(304, new EntityTag("abc"));
        assertPreconditionStatus(304, new EntityTag("123"));
        assertPreconditionStatus(304, new EntityTag("x,y"));
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("124")));
    }

    @Test
    public void testMalformedEtagsAreSkipped() {
        String[] malformed = {
            "w/\"zzz\"", "W/ \"zzz\"", "W/\"zzz\" \"yyy\"", "\"zzz\"yyy", "\"x,zzz,y\" \"yyy\"", ""
        };
        for (String tag : malformed) {
            for (String value : new String[] {tag + ", \"123\"", "\"123\", " + tag,
                                              "\"abc\"," + tag + ",\"123\""}) {
                metadata.clear();
                metadata.putSingle(HttpHeaders.IF_NONE_MATCH, value);
                assertPreconditionStatus(304, new EntityTag("123"));
                assertNull(value, new RequestImpl(m).evaluatePreconditions(new EntityTag("zzz")));

                metadata.clear();
                metadata.putSingle(HttpHeaders.IF_MATCH, value);
                assertNull(value, new RequestImpl(m).evaluatePreconditions(new EntityTag("123")));
                assertPreconditionStatus(412, new EntityTag("zzz"));
            }
        }
    }

    @Test
    public void testMissingCommaBetweenEtags() {
        metadata.putSingle(HttpHeaders.IF_NONE_MATCH, "W/\"zzz\" \"123\"");
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("zzz")));
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("123")));

        metadata.clear();
        metadata.putSingle(HttpHeaders.IF_MATCH, "\"zzz\" \"123\"");
        assertPreconditionStatus(412, new EntityTag("zzz"));
        assertPreconditionStatus(412, new EntityTag("123"));
    }

    @Test
    public void testUnclosedQuote() {
        metadata.putSingle(HttpHeaders.IF_MATCH, "\"123\", \"x,zzz,y");
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("123")));
        assertPreconditionStatus(412, new EntityTag("zzz"));

        metadata.clear();
        metadata.putSingle(HttpHeaders.IF_NONE_MATCH, "\"123\", \"x,zzz,y");
        assertPreconditionStatus(304, new EntityTag("123"));
        assertNull(new RequestImpl(m).evaluatePreconditions(new EntityTag("zzz")));
    }

    @Test
    public void testStarInSeparateHeader() {
        metadata.add(HttpHeaders.IF_NONE_MATCH, "\"abc\"");
        metadata.add(HttpHeaders.IF_NONE_MATCH, "*");
        m.put(Message.HTTP_REQUEST_METHOD, "PUT");

        assertPreconditionStatus(412, new EntityTag("123"));
    }

    @Test
    public void testNoResourceIfMatch() {
        assertNull(new RequestImpl(m).evaluatePreconditions());

        metadata.putSingle(HttpHeaders.IF_MATCH, "*");
        assertNull(new RequestImpl(m).evaluatePreconditions());

        metadata.putSingle(HttpHeaders.IF_MATCH, "W/ \"zzz\", \"x,y\", \"123\"");
        assertNoResourcePreconditionFailed(new EntityTag("x,y"));

        metadata.putSingle(HttpHeaders.IF_MATCH, "\"abc\", *");
        assertNoResourcePreconditionFailed(new EntityTag("abc"));

        metadata.putSingle(HttpHeaders.IF_MATCH, "W/ \"zzz\"");
        assertNoResourcePreconditionFailed(null);
    }

    @Test
    public void testNoResourceIfNoneMatch() {
        metadata.putSingle(HttpHeaders.IF_NONE_MATCH, "\"abc\", \"123\"");
        assertNull(new RequestImpl(m).evaluatePreconditions());
    }

    private void assertNoResourcePreconditionFailed(EntityTag eTag) {
        ResponseBuilder rb = new RequestImpl(m).evaluatePreconditions();
        assertNotNull("Precondition must not be met", rb);
        Response response = rb.build();
        assertEquals(412, response.getStatus());
        assertEquals(eTag, response.getEntityTag());
    }

    private void assertPreconditionStatus(int status, EntityTag eTag) {
        ResponseBuilder rb = new RequestImpl(m).evaluatePreconditions(eTag);
        assertNotNull("Precondition must not be met", rb);
        assertEquals(status, rb.build().getStatus());
    }
}
