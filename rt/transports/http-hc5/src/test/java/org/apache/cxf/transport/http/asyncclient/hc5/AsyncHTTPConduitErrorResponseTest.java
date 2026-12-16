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

package org.apache.cxf.transport.http.asyncclient.hc5;

import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javax.xml.namespace.QName;
import javax.xml.transform.Source;
import javax.xml.transform.stream.StreamSource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import jakarta.xml.ws.Dispatch;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPBinding;
import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.helpers.IOUtils;
import org.apache.cxf.message.Message;
import org.apache.cxf.transport.http.HTTPException;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeThat;

/**
 * HTTPConduit does not read the body of an error response other than 500. When the body did not fit into
 * the SharedInputBuffer, the I/O dispatcher stayed blocked and every later call on it hung.
 */
public class AsyncHTTPConduitErrorResponseTest {
    private static final QName SERVICE = new QName("urn:test", "Service");
    private static final QName PORT = new QName("urn:test", "Port");
    private static final String REQUEST = "<ping xmlns=\"urn:test\"/>";

    private final AtomicInteger requests = new AtomicInteger();
    private ExecutorService executor;
    private HttpServer server;
    private Bus bus;

    @Before
    public void setUp() throws IOException {
        executor = Executors.newCachedThreadPool();
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        // writing the large body blocks its handler, the next request needs another thread
        server.setExecutor(executor);
        server.createContext("/", ex -> {
            ex.getRequestBody().readAllBytes();
            if (ex.getRequestURI().getPath().startsWith("/endless")) {
                requests.incrementAndGet();
                writeEndlessBody(ex);
                return;
            }
            if (ex.getRequestURI().getPath().startsWith("/stalled")) {
                requests.incrementAndGet();
                ex.sendResponseHeaders(502, 1024);
                ex.getResponseBody().write('x');
                ex.getResponseBody().flush();
                return;
            }
            // the first body is much larger than the SharedInputBuffer
            String body = requests.incrementAndGet() == 1 ? "x".repeat(1024 * 1024) : "Bad Gateway";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/plain");
            ex.sendResponseHeaders(502, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();

        bus = BusFactory.newInstance().createBus();
        // a single I/O dispatcher, so that the second call gets the one the first call used
        bus.setProperty(AsyncHTTPConduitFactory.THREAD_COUNT, 1);
    }

    @After
    public void tearDown() {
        server.stop(0);
        executor.shutdownNow();
        bus.shutdown(true);
    }

    @Test(timeout = 30000)
    public void testCallAfterErrorResponseWithLargeBody() {
        callTwice("/service", null);
    }

    @Test(timeout = 30000)
    public void testErrorResponseWithEndlessBody() {
        // reading up to the default limit takes too long, see the binary-max-size-test execution in pom.xml
        assumeThat(IOUtils.DEFAULT_BINARY_MAX_SIZE, lessThanOrEqualTo(65536));
        callTwice("/endless", null);
    }

    @Test(timeout = 30000)
    public void testErrorResponseWithStalledBody() {
        callTwice("/stalled", 1000L);
    }

    private void callTwice(String path, Long receiveTimeout) {
        // with a timeout the test method runs in its own thread, the bus has to be set in it
        BusFactory.setThreadDefaultBus(bus);
        Service service = Service.create(SERVICE);
        service.addPort(PORT, SOAPBinding.SOAP11HTTP_BINDING,
            "http://localhost:" + server.getAddress().getPort() + path);
        Dispatch<Source> dispatch = service.createDispatch(PORT, Source.class, Service.Mode.PAYLOAD);
        dispatch.getRequestContext().put(AsyncHTTPConduit.USE_ASYNC, Boolean.TRUE);
        if (receiveTimeout != null) {
            dispatch.getRequestContext().put(Message.RECEIVE_TIMEOUT, receiveTimeout);
        }

        for (int call = 1; call <= 2; call++) {
            try {
                dispatch.invoke(new StreamSource(new StringReader(REQUEST)));
                fail("HTTP 502 expected");
            } catch (WebServiceException e) {
                assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof HTTPException);
                assertEquals(502, ((HTTPException)e.getCause()).getResponseCode());
            }
        }
        assertEquals(2, requests.get());
    }

    private static void writeEndlessBody(HttpExchange ex) throws IOException {
        byte[] chunk = new byte[8192];
        ex.sendResponseHeaders(502, 0);
        try (OutputStream os = ex.getResponseBody()) {
            while (true) {
                os.write(chunk);
                os.flush();
                // slow, so that a too high limit times out
                Thread.sleep(10);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
