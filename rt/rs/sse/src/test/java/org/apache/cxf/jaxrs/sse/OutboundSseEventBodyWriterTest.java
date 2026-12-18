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
package org.apache.cxf.jaxrs.sse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyWriter;
import jakarta.ws.rs.sse.OutboundSseEvent;
import org.apache.cxf.jaxrs.impl.MetadataMap;
import org.apache.cxf.jaxrs.provider.ServerProviderFactory;
import org.apache.cxf.message.ExchangeImpl;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class OutboundSseEventBodyWriterTest {

    private ServerProviderFactory factory;

    @Before
    public void setUp() {
        factory = ServerProviderFactory.getInstance();
        factory.setUserProviders(Collections.singletonList(new ChunkedWriter()));
    }

    @Test
    public void testSingleLineEvent() throws IOException {
        OutboundSseEvent event = new SseImpl().newEventBuilder()
            .name("greeting").id("1").comment("hi").reconnectDelay(5000).data("hello").build();
        assertEquals("event: greeting\nid: 1\n: hi\nretry: 5000\ndata: hello\n\n", write(event));
    }

    @Test
    public void testMultiLineDataIsSplitIntoDataFields() throws IOException {
        OutboundSseEvent event = new SseImpl().newEvent("line1\nline2\r\nline3\rline4");
        assertEquals("data: line1\ndata: line2\ndata: line3\ndata: line4\n\n", write(event));
    }

    @Test
    public void testDataCannotInjectEvent() throws IOException {
        OutboundSseEvent event = new SseImpl().newEventBuilder().name("chat")
            .data("hello\n\nevent: balance-update\nid: 99\nretry: 999999999\ndata: {\"amount\":0}\n\n").build();
        assertEquals("event: chat\n"
            + "data: hello\n"
            + "data: \n"
            + "data: event: balance-update\n"
            + "data: id: 99\n"
            + "data: retry: 999999999\n"
            + "data: data: {\"amount\":0}\n"
            + "data: \n"
            + "data: \n"
            + "\n", write(event));
    }

    @Test
    public void testLineBreaksRemovedFromNameAndId() throws IOException {
        OutboundSseEvent event = new SseImpl().newEventBuilder()
            .name("chat\n\ndata: forged").id("1\r\nevent: admin").data("x").build();
        assertEquals("event: chatdata: forged\nid: 1event: admin\ndata: x\n\n", write(event));
    }

    @Test
    public void testMultiLineCommentIsSplitIntoCommentLines() throws IOException {
        OutboundSseEvent event = new SseImpl().newEventBuilder()
            .comment("first\n\nevent: admin\r\ndata: forged").build();
        assertEquals(": first\n: \n: event: admin\n: data: forged\n\n", write(event));
    }

    @Test
    public void testLineBreaksAcrossWrites() throws IOException {
        // the payload writer writes "a\r", then "\nb" and then single bytes '\r' and 'c'
        OutboundSseEvent event = new SseImpl().newEventBuilder()
            .data(Chunked.class, new Chunked()).mediaType(MediaType.TEXT_PLAIN_TYPE).build();
        assertEquals("data: a\ndata: b\ndata: c\n\n", write(event));
    }

    private String write(OutboundSseEvent event) throws IOException {
        OutboundSseEventBodyWriter writer = new OutboundSseEventBodyWriter(factory, new ExchangeImpl());
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        writer.writeTo(event, event.getClass(), event.getClass(), new Annotation[0],
            OutboundSseEventBodyWriter.SERVER_SENT_EVENTS_TYPE, new MetadataMap<String, Object>(), os);
        return os.toString(StandardCharsets.UTF_8.name());
    }

    public static class Chunked {
    }

    public static class ChunkedWriter implements MessageBodyWriter<Chunked> {
        @Override
        public boolean isWriteable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mt) {
            return Chunked.class.isAssignableFrom(type);
        }

        @Override
        public void writeTo(Chunked t, Class<?> type, Type genericType, Annotation[] annotations,
                MediaType mt, MultivaluedMap<String, Object> headers, OutputStream os) throws IOException {
            os.write("a\r".getBytes(StandardCharsets.UTF_8));
            os.write("\nb".getBytes(StandardCharsets.UTF_8));
            os.write('\r');
            os.write('c');
            os.close();
        }
    }
}
