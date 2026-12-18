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

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyWriter;
import jakarta.ws.rs.ext.Provider;
import jakarta.ws.rs.sse.OutboundSseEvent;
import org.apache.cxf.jaxrs.provider.ServerProviderFactory;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;

@Provider
public class OutboundSseEventBodyWriter implements MessageBodyWriter<OutboundSseEvent> {
    public static final String SERVER_SENT_EVENTS = "text/event-stream";
    public static final MediaType SERVER_SENT_EVENTS_TYPE = MediaType.valueOf(SERVER_SENT_EVENTS);

    private static final byte[] COMMENT = ": ".getBytes(StandardCharsets.UTF_8);
    private static final byte[] EVENT = "event: ".getBytes(StandardCharsets.UTF_8);
    private static final byte[] ID = "id: ".getBytes(StandardCharsets.UTF_8);
    private static final byte[] RETRY = "retry: ".getBytes(StandardCharsets.UTF_8);
    private static final byte[] DATA = "data: ".getBytes(StandardCharsets.UTF_8);
    private static final byte[] NEW_LINE = "\n".getBytes(StandardCharsets.UTF_8);
    private static final Pattern LINE_BREAK = Pattern.compile("\r\n|\r|\n");

    private ServerProviderFactory factory;
    private Message message;

    protected OutboundSseEventBodyWriter() {
    }

    public OutboundSseEventBodyWriter(final ServerProviderFactory factory, final Exchange exchange) {
        this.factory = factory;
        this.message = new MessageImpl();
        this.message.setExchange(exchange);
    }


    @Override
    public boolean isWriteable(Class<?> cls, Type type, Annotation[] anns, MediaType mt) {
        return OutboundSseEvent.class.isAssignableFrom(cls) || SERVER_SENT_EVENTS_TYPE.isCompatible(mt);
    }

    @Override
    public void writeTo(OutboundSseEvent p, Class<?> cls, Type t, Annotation[] anns,
            MediaType mt, MultivaluedMap<String, Object> headers, OutputStream os)
                throws IOException, WebApplicationException {

        // CR and LF end a field in the event stream format, so they must not be written
        // as part of a field value: they are removed from the event name and id, and a
        // comment or a data payload spanning several lines is written as several fields.
        // See https://html.spec.whatwg.org/multipage/server-sent-events.html#parsing-an-event-stream:
        //
        //   stream        = [ bom ] *event
        //   event         = *( comment / field ) end-of-line
        //   comment       = colon *any-char end-of-line
        //   field         = 1*name-char [ colon [ space ] *any-char ] end-of-line
        //   end-of-line   = ( cr lf / cr / lf )
        if (p.getName() != null) {
            os.write(EVENT);
            os.write(removeLineBreaks(p.getName()).getBytes(StandardCharsets.UTF_8));
            os.write(NEW_LINE);
        }

        if (p.getId() != null) {
            os.write(ID);
            os.write(removeLineBreaks(p.getId()).getBytes(StandardCharsets.UTF_8));
            os.write(NEW_LINE);
        }

        if (p.getComment() != null) {
            for (String line : LINE_BREAK.split(p.getComment(), -1)) {
                os.write(COMMENT);
                os.write(line.getBytes(StandardCharsets.UTF_8));
                os.write(NEW_LINE);
            }
        }

        if (p.getReconnectDelay() > 0) {
            os.write(RETRY);
            os.write(Long.toString(p.getReconnectDelay()).getBytes(StandardCharsets.UTF_8));
            os.write(NEW_LINE);
        }

        if (p.getData() != null) {
            Class<?> payloadClass = p.getType();
            Type payloadType = p.getGenericType();
            if (payloadType == null) {
                payloadType = payloadClass;
            }

            if (payloadType == null && payloadClass == null) {
                payloadType = Object.class;
                payloadClass = Object.class;
            }

            os.write(DATA);
            writePayloadTo(payloadClass, payloadType, anns, p.getMediaType(), headers, p.getData(),
                new DataLinesOutputStream(os));
            os.write(NEW_LINE);
        }

        os.write(NEW_LINE);
    }

    @SuppressWarnings("unchecked")
    private<T> void writePayloadTo(Class<T> cls, Type type, Annotation[] anns, MediaType mt,
            MultivaluedMap<String, Object> headers, Object data, OutputStream os)
                throws IOException, WebApplicationException {

        MessageBodyWriter<T> writer = null;
        if (message != null && factory != null) {
            writer = factory.createMessageBodyWriter(cls, type, anns, mt, message);
        }

        if (writer == null) {
            throw new InternalServerErrorException("No suitable message body writer for class: " + cls.getName());
        }

        writer.writeTo((T)data, cls, type, anns, mt, headers, os);
    }

    private static String removeLineBreaks(String value) {
        return value.indexOf('\r') == -1 && value.indexOf('\n') == -1
            ? value : value.replace("\r", "").replace("\n", "");
    }

    /**
     * Writes a data payload which may span several lines: every line break (CR, LF or CRLF)
     * in the payload starts a new "data:" field, so the payload cannot end the event or add
     * other fields to it. The underlying stream is not closed by close().
     */
    private static final class DataLinesOutputStream extends FilterOutputStream {
        private boolean lastWasCr;

        DataLinesOutputStream(OutputStream os) {
            super(os);
        }

        @Override
        public void write(int b) throws IOException {
            if (b == '\r') {
                lastWasCr = true;
                newDataLine();
            } else if (b == '\n') {
                if (!lastWasCr) {
                    newDataLine();
                }
                lastWasCr = false;
            } else {
                lastWasCr = false;
                out.write(b);
            }
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            int start = off;
            int end = off + len;
            for (int i = off; i < end; i++) {
                if (b[i] == '\r' || b[i] == '\n') {
                    if (i > start) {
                        out.write(b, start, i - start);
                        lastWasCr = false;
                    }
                    write(b[i]);
                    start = i + 1;
                }
            }
            if (end > start) {
                out.write(b, start, end - start);
                lastWasCr = false;
            }
        }

        @Override
        public void close() throws IOException {
            flush();
        }

        private void newDataLine() throws IOException {
            out.write(NEW_LINE);
            out.write(DATA);
        }
    }

    @Override
    public long getSize(OutboundSseEvent t, Class<?> type, Type genericType, Annotation[] annotations,
            MediaType mediaType) {
        return -1;
    }
}
