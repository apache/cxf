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

package org.apache.cxf.systest.jaxrs;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import org.apache.cxf.Bus;
import org.apache.cxf.jaxrs.JAXRSServerFactoryBean;
import org.apache.cxf.jaxrs.lifecycle.SingletonResourceProvider;
import org.apache.cxf.jaxrs.model.AbstractResourceInfo;
import org.apache.cxf.testutil.common.AbstractClientServerTestBase;
import org.apache.cxf.testutil.common.AbstractServerTestServerBase;

import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Data written to the injected HttpServletResponse output stream and flushed
 * must reach the client before the resource method returns.
 */
public class JAXRSServletResponseFlushTest extends AbstractClientServerTestBase {
    public static final String PORT = allocatePort(JAXRSServletResponseFlushTest.class);

    // the server runs in process, so the resource and the test share this latch;
    // it is recreated per test so that a surefire rerun does not pass on a released latch
    static volatile CountDownLatch clientGotFirstEvent;

    @Path("/stream")
    public static class StreamingResource {
        @GET
        public void stream(@Context HttpServletResponse response) throws Exception {
            response.setStatus(200);
            response.setContentType("text/event-stream");
            OutputStream os = response.getOutputStream();
            os.write("data: 1\n\n".getBytes(StandardCharsets.UTF_8));
            os.flush();
            // hold the response open until the client has seen the first event
            clientGotFirstEvent.await(20, TimeUnit.SECONDS);
            os.write("data: 2\n\n".getBytes(StandardCharsets.UTF_8));
            os.flush();
        }
    }

    public static class Server extends AbstractServerTestServerBase {
        @Override
        protected org.apache.cxf.endpoint.Server createServer(Bus bus) throws Exception {
            JAXRSServerFactoryBean sf = new JAXRSServerFactoryBean();
            sf.setResourceClasses(StreamingResource.class);
            sf.setResourceProvider(StreamingResource.class,
                                   new SingletonResourceProvider(new StreamingResource()));
            sf.setAddress("http://localhost:" + PORT + "/");
            return sf.create();
        }
    }

    @BeforeClass
    public static void startServers() throws Exception {
        AbstractResourceInfo.clearAllMaps();
        assertTrue("server did not launch correctly", launchServer(Server.class, true));
    }

    @Test
    public void testFlushReachesClientBeforeResponseCompletes() throws Exception {
        clientGotFirstEvent = new CountDownLatch(1);
        HttpURLConnection conn = (HttpURLConnection)
            new URL("http://localhost:" + PORT + "/stream").openConnection();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            // the headers are not sent before the first flush either, so the whole read is time boxed
            Future<String> firstEvent = executor.submit(() -> new BufferedReader(
                new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)).readLine());
            try {
                assertEquals("data: 1", firstEvent.get(5, TimeUnit.SECONDS));
            } catch (TimeoutException ex) {
                fail("flushed event was not sent before the resource method returned");
            }
        } finally {
            clientGotFirstEvent.countDown();
            executor.shutdownNow();
            conn.disconnect();
        }
    }
}
