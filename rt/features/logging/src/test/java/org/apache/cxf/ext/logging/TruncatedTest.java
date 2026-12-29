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
package org.apache.cxf.ext.logging;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.CharArrayWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.apache.cxf.ext.logging.event.LogEvent;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.PhaseInterceptor;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;



public class TruncatedTest {

    @Test
    public void truncatedOutboundInterceptorOutputStream() throws IOException {

        Message message = new MessageImpl();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        message.setContent(OutputStream.class, outputStream);
        Exchange exchange = new ExchangeImpl();
        message.setExchange(exchange);
        LogEventSenderMock logEventSender = new LogEventSenderMock();
        LoggingOutInterceptor interceptor = new LoggingOutInterceptor(logEventSender);
        interceptor.setLimit(1); // set limit to 1 byte in order to get a truncated message!
        interceptor.handleMessage(message);
        byte[] payload = "TestMessage".getBytes(StandardCharsets.UTF_8);

        OutputStream out = message.getContent(OutputStream.class);
        out.write(payload);
        out.close();
        LogEvent event = logEventSender.getLogEvent();
        assertNotNull(event);
        assertEquals("T", event.getPayload()); // only the first byte is read!
        assertTrue(event.isTruncated());
    }

    @Test
    public void truncatedOutboundInterceptorWriter() throws IOException {

        Message message = new MessageImpl();
        StringWriter stringWriter = new StringWriter();
        message.setContent(Writer.class, stringWriter);
        Exchange exchange = new ExchangeImpl();
        message.setExchange(exchange);
        LogEventSenderMock logEventSender = new LogEventSenderMock();
        LoggingOutInterceptor interceptor = new LoggingOutInterceptor(logEventSender);
        interceptor.setLimit(1); // set limit to 1 byte in order to get a truncated message!
        interceptor.handleMessage(message);

        Writer out = message.getContent(Writer.class);
        out.write("TestMessage");
        out.close();
        LogEvent event = logEventSender.getLogEvent();
        assertNotNull(event);
        assertEquals("T", event.getPayload()); // only the first byte is read!
        assertTrue(event.isTruncated());
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    @Test
    public void truncatedInboundInterceptorInputStream() throws IOException {

        Message message = new MessageImpl();
        ByteArrayInputStream inputStream = new ByteArrayInputStream("TestMessage".getBytes(StandardCharsets.UTF_8));
        message.setContent(InputStream.class, inputStream);
        Exchange exchange = new ExchangeImpl();
        message.setExchange(exchange);
        LogEventSenderMock logEventSender = new LogEventSenderMock();
        LoggingInInterceptor interceptor = new LoggingInInterceptor(logEventSender);
        interceptor.setLimit(1); // set limit to 1 byte in order to get a truncated message!

        Collection<PhaseInterceptor<? extends Message>> interceptors = interceptor.getAdditionalInterceptors();
        for (PhaseInterceptor intercept : interceptors) {
            intercept.handleMessage(message);
        }

        interceptor.handleMessage(message);

        LogEvent event = logEventSender.getLogEvent();
        assertNotNull(event);
        assertEquals("T", event.getPayload()); // only the first byte is read!
        assertTrue(event.isTruncated());
    }
    
    @SuppressWarnings({ "rawtypes", "unchecked" })
    @Test
    public void truncatedInboundInterceptorReader() throws IOException {

        Message message = new MessageImpl();
        StringReader stringReader = new StringReader("TestMessage");
        message.setContent(Reader.class, stringReader);
        Exchange exchange = new ExchangeImpl();
        message.setExchange(exchange);
        LogEventSenderMock logEventSender = new LogEventSenderMock();
        LoggingInInterceptor interceptor = new LoggingInInterceptor(logEventSender);
        interceptor.setLimit(1); // set limit to 1 byte in order to get a truncated message!

        Collection<PhaseInterceptor<? extends Message>> interceptors = interceptor.getAdditionalInterceptors();
        for (PhaseInterceptor intercept : interceptors) {
            intercept.handleMessage(message);
        }

        interceptor.handleMessage(message);

        LogEvent event = logEventSender.getLogEvent();
        assertNotNull(event);
        assertEquals("T", event.getPayload()); // only the first byte is read!
        assertTrue(event.isTruncated());
    }

    @Test
    public void sensitiveValueCutByTheLimit() throws IOException {
        String[][] cases = {
            // text up to the limit, rest of the message, expected in the log
            {"<a><user>u</user><password>sec", "ret</password></a>", "<a><user>u</user><password>XXX"},
            {"<a><password>secret</pass", "word></a>", "<a><password>XXX"},
            {"<a><password>secret</password", "></a>", "<a><password>XXX"},
            {"<a><password>x</password><password>sec", "ret</password></a>",
                "<a><password>XXX</password><password>XXX"},
            // namespace prefix, attributes and line breaks in the start tag
            {"<n:password a=\"1\"\n b='2' >sec", "ret</n:password>", "<n:password a=\"1\"\n b='2' >XXX"},
            // content with elements, also with the same or another sensitive name
            {"<password><old>sec</old><new/>ret", "</password>", "<password>XXX"},
            {"<password><password>x</password>sec", "ret</password>", "<password>XXX"},
            {"<password><pin>1</pin>sec", "ret</password>", "<password>XXX"},
            {"<password><![CDATA[sec > ", "ret]]></password>", "<password>XXX"},
            // an end tag inside of CDATA or a comment does not close the element
            {"<password><![CDATA[</password>]]>sec", "ret</password>", "<password>XXX"},
            {"<password><!-- </password> -->sec", "ret</password>", "<password>XXX"},
            {"<password><!-- </password>sec", "ret --></password>", "<password>XXX"},
            {"<password><![CDATA[x]]></password><user>us", "er</user>", "<password>XXX</password><user>us"},
            {"<password><!-- x --></password><user>us", "er</user>", "<password>XXX</password><user>us"},
            {"<password><?x </password>?>sec", "ret</password>", "<password>XXX"},
            {"<password><?x y?></password><user>us", "er</user>", "<password>XXX</password><user>us"},
            // but a sensitive element inside of them is masked too
            {"<a><![CDATA[<password>sec", "ret</password>]]></a>", "<a><![CDATA[<password>XXX"},
            {"<a><!-- b='c --><password>sec", "ret</password></a>", "<a><!-- b='c --><password>XXX"},
            {"<a><!-- <b c='d --><password>it's sec", "ret</password></a>", "<a><!-- <b c='d --><password>XXX"},
            {"<a><!-- <b pwd='d --><password>it's sec", "ret</password></a>", "<a><!-- <b pwd='d --><password>XXX"},
            // sensitive attributes, with both kinds of quotes
            {"<a><b pwd=\"x\" c='1' pwd = \"se'c", "ret\"/></a>", "<a><b pwd=\"XXX\" c='1' pwd = \"XXX"},
            {"<a><b n:pwd='se\"c", "ret'/></a>", "<a><b n:pwd='XXX"},
            {"<a><b pwd='x'>pwd</b><c d=\"te", "xt\"/></a>", "<a><b pwd='XXX'>pwd</b><c d=\"te"},
            {"<a><b x-pwd='x' oldpwd='y' pwd='sec", "ret'/></a>", "<a><b x-pwd='XXX' oldpwd='y' pwd='XXX"},
            {"<a><b pwd c='te", "xt'/></a>", "<a><b pwd c='te"},
            {"<a><b xyd='te", "xt'/></a>", "<a><b xyd='te"},
            {"<a>&lt;b pwd='sec", "ret'/&gt;</a>", "<a>&lt;b pwd='XXX"},
            // the name and a quote inside of the value of another attribute; what is before is masked as if not cut
            {"<a note='pwd=\"' pwd=\"sec", "ret\"/>", "<a note='pwd=\"XXX\"XXX"},
            {"<a note=\"pwd='\" pwd='sec'><b>te", "xt</b></a>", "<a note=\"pwd='XXX'XXX'><b>te"},
            {"<a note='pwd=\"sec", "ret\"'/>", "<a note='pwd=\"XXX"},
            // '>' inside of an attribute of a sensitive element
            {"<a><password pwd=\"se>c\">sec", "ret</password></a>", "<a><password pwd=\"XXX\">XXX"},
            {"<a><password pwd='se>c", "ret'>secret</password></a>", "<a><password pwd='XXX"},
            {"<a><password b='1>0'>sec", "ret</password></a>", "<a><password b='1>0'>XXX"},
            // not an attribute: the quotes are in the text, with a start tag between them
            {"<a>pwd='</a><password>sec'", "ret</password>", "<a>pwd='</a><password>XXX"},
            {"<a>pwd=\"</a><password>sec\"", "ret</password>", "<a>pwd=\"</a><password>XXX"},
            {"<a><b pwd=\"se<c", "ret\"/></a>", "<a><b pwd=\"XXX"},
            // cut at another place
            {"<a><password>secret</password><user>us", "er</user></a>", "<a><password>XXX</password><user>us"},
            {"<a><password/><password b='1' /><user>us", "er</user></a>",
                "<a><password/><password b='1' /><user>us"},
            {"<a><password b='/>'>sec", "ret</password></a>", "<a><password b='/>'>XXX"},
            {"<a><password b='1>0'/><user>us", "er</user></a>", "<a><password b='1>0'/><user>us"},
            {"<pin7>1</pin7><pin42>sec", "ret</pin42>", "<pin7>1</pin7><pin42>XXX"},
            {"<a><password", ">secret</password></a>", "<a><password"},
            {"<a><password-hint>te", "xt</password-hint></a>", "<a><password-hint>te"},
            {"<a><monkey>te", "xt</monkey></a>", "<a><monkey>te"},
            {"<a><oldpassword>te", "xt</oldpassword></a>", "<a><oldpassword>te"},
            {"<a>1 > 0 </password> <>te", "xt</a>", "<a>1 > 0 </password> <>te"},
            {"1 > 0 <password>sec", "ret</password>", "1 > 0 <password>XXX"},
            // not cut
            {"<html><password>text<br><b pwd='text", "", "<html><password>text<br><b pwd='text"},
        };
        for (String[] c : cases) {
            for (String contentType : new String[] {"text/xml", "text/html"}) {
                for (LogEvent event : logWithLimit(c[0], c[1], contentType)) {
                    assertEquals(c[2], event.getPayload());
                    assertEquals(!c[1].isEmpty(), event.isTruncated());
                }
            }
            for (String contentType : new String[] {"text/plain", null}) {
                for (LogEvent event : logWithLimit(c[0], c[1], contentType)) {
                    assertEquals(c[0], event.getPayload());
                }
            }
        }
    }

    @Test
    public void truncatedMessageWithoutSensitiveNames() {
        Message message = new MessageImpl();
        message.put(Message.CONTENT_TYPE, "text/xml");
        String text = "<a><password pwd='x'>te";
        MaskSensitiveHelper helper = new MaskSensitiveHelper();
        assertSame(text, helper.maskTruncatedValue(message, text));
        helper.addSensitiveAttributeNames(Collections.singleton("pwd"));
        assertEquals("<a><password pwd='XXX'>te", helper.maskTruncatedValue(message, text));
    }

    /** Logs the message with the limit after its first part: in and out, with streams and with characters. */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static List<LogEvent> logWithLimit(String start, String rest, String contentType) throws IOException {
        final String content = start + rest;
        final byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        final Set<String> elements = new HashSet<>(Arrays.asList("password", "pi(n|N)", "pin\\d+", "secret|key"));
        final TestEventSender sender = new TestEventSender();
        for (int way = 0; way < 5; way++) {
            final Message message = new MessageImpl();
            message.setExchange(new ExchangeImpl());
            message.put(Message.CONTENT_TYPE, contentType);
            final AbstractLoggingInterceptor interceptor = way < 2 ? new LoggingInInterceptor(sender)
                : new LoggingOutInterceptor(sender);
            interceptor.setLimit(start.length());
            interceptor.setSensitiveElementNames(Collections.singleton("a")); // replaced by the next line
            interceptor.setSensitiveElementNames(elements);
            interceptor.setSensitiveAttributeNames(Collections.singleton("d")); // replaced by the next line
            interceptor.setSensitiveAttributeNames(new HashSet<>(Arrays.asList("pwd", "x.d")));
            if (way == 0) {
                message.setContent(InputStream.class, new ByteArrayInputStream(bytes));
            } else if (way == 1) {
                message.setContent(Reader.class, new StringReader(content));
            } else if (way == 2) {
                message.setContent(OutputStream.class, new ByteArrayOutputStream());
            } else {
                message.setContent(Writer.class, way == 3 ? new StringWriter() : new CharArrayWriter());
            }
            if (way < 2) {
                for (PhaseInterceptor additional : interceptor.getAdditionalInterceptors()) {
                    additional.handleMessage(message);
                }
            }
            interceptor.handleMessage(message);
            if (way == 2) {
                try (OutputStream out = message.getContent(OutputStream.class)) {
                    out.write(bytes);
                }
            } else if (way > 2) {
                try (Writer out = message.getContent(Writer.class)) {
                    for (char c : content.toCharArray()) {
                        out.write(c);
                    }
                }
            }
        }
        assertEquals(5, sender.getEvents().size());
        return sender.getEvents();
    }
}
