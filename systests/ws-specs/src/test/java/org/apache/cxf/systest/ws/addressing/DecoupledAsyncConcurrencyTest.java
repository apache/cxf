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

package org.apache.cxf.systest.ws.addressing;

import java.io.Closeable;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.xml.namespace.QName;

import jakarta.jws.WebService;
import jakarta.xml.ws.BindingProvider;
import jakarta.xml.ws.Response;
import jakarta.xml.ws.soap.AddressingFeature;
import org.apache.cxf.BusFactory;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.frontend.ClientProxy;
import org.apache.cxf.jaxws.EndpointImpl;
import org.apache.cxf.testutil.common.AbstractBusClientServerTestBase;
import org.apache.cxf.testutil.common.AbstractBusTestServerBase;
import org.apache.cxf.transport.Destination;
import org.apache.cxf.ws.addressing.MAPAggregator;
import org.apache.cxf.ws.addressing.WSAContextUtils;
import org.apache.cxf.ws.addressing.WSAddressingFeature;
import org.apache.hello_world_soap_http.BaseGreeterImpl;
import org.apache.hello_world_soap_http.Greeter;
import org.apache.hello_world_soap_http.SOAPService;
import org.apache.hello_world_soap_http.types.GreetMeResponse;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Checks that several asynchronous WS-Addressing requests can be outstanding at the
 * same time on one decoupled (non-anonymous wsa:ReplyTo) endpoint, and that each
 * response is delivered to the request it relates to, even when the responses come
 * back in a different order from the requests. Also checks that clients sharing a
 * decoupled endpoint keep working when one of them is closed.
 */
public class DecoupledAsyncConcurrencyTest extends AbstractBusClientServerTestBase {
    static final String PORT = allocatePort(DecoupledAsyncConcurrencyTest.class);
    static final String DECOUPLED_PORT = allocatePort(DecoupledAsyncConcurrencyTest.class, 1);
    static final String ADDRESS = "http://localhost:" + PORT + "/SoapContext/SoapPort";
    static final String REPLY_TO = "http://localhost:" + DECOUPLED_PORT + "/decoupled_endpoint";

    private static final QName SERVICE_NAME =
        new QName("http://apache.org/hello_world_soap_http", "SOAPServiceAddressing");
    private static final QName PORT_NAME =
        new QName("http://apache.org/hello_world_soap_http", "SoapPort");
    private static final int REQUESTS = 10;
    private static final long DELAY_STEP_MS = 100;

    public static class Server extends AbstractBusTestServerBase {
        EndpointImpl ep;

        protected void run() {
            ep = new EndpointImpl(BusFactory.getDefaultBus(), new DelayingGreeterImpl());
            ep.getFeatures().add(new WSAddressingFeature());
            ep.publish(ADDRESS);
        }

        public void tearDown() {
            ep.stop();
            ep = null;
        }
    }

    /**
     * greetMe("name:delayMs") sleeps for delayMs before answering "Hello name".
     */
    @WebService(serviceName = "SOAPServiceAddressing",
                portName = "SoapPort",
                endpointInterface = "org.apache.hello_world_soap_http.Greeter",
                targetNamespace = "http://apache.org/hello_world_soap_http",
                wsdlLocation = "testutils/hello_world.wsdl")
    public static class DelayingGreeterImpl extends BaseGreeterImpl {
        @Override
        public String greetMe(String me) {
            int idx = me.lastIndexOf(':');
            if (idx > 0) {
                try {
                    Thread.sleep(Long.parseLong(me.substring(idx + 1)));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                me = me.substring(0, idx);
            }
            return "Hello " + me;
        }
    }

    @BeforeClass
    public static void startServers() throws Exception {
        System.setProperty("org.apache.cxf.ws.addressing.decoupled.enabled", "true");
        assertTrue("server did not launch correctly", launchServer(Server.class, true));
        createStaticBus();
    }

    @AfterClass
    public static void cleanup() throws Exception {
        System.clearProperty("org.apache.cxf.ws.addressing.decoupled.enabled");
    }

    private Greeter createGreeter(SOAPService service) throws Exception {
        Greeter greeter = service.getPort(PORT_NAME, Greeter.class, new AddressingFeature());
        updateAddressPort(greeter, PORT);
        ((BindingProvider)greeter).getRequestContext().put(WSAContextUtils.REPLYTO_PROPERTY, REPLY_TO);
        return greeter;
    }

    private SOAPService createService() {
        URL wsdl = getClass().getResource("/wsdl/hello_world.wsdl");
        return new SOAPService(wsdl, SERVICE_NAME);
    }

    private static Destination decoupledDestination(Greeter greeter) {
        Client client = ClientProxy.getClient(greeter);
        return client.getEndpoint().getEndpointInfo()
            .getProperty(MAPAggregator.DECOUPLED_DESTINATION, Destination.class);
    }

    /** Later requests get shorter delays, so responses come back in reverse order. */
    private static long delayFor(int i) {
        return (REQUESTS - i) * DELAY_STEP_MS;
    }

    @Test
    public void testConcurrentAsyncRequestsOneClient() throws Exception {
        Greeter greeter = createGreeter(createService());
        try {
            List<Response<GreetMeResponse>> responses = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                responses.add(greeter.greetMeAsync("req" + i + ":" + delayFor(i)));
            }
            for (int i = 0; i < REQUESTS; i++) {
                assertEquals("Hello req" + i, responseOf(responses.get(i)));
            }
        } finally {
            ((Closeable)greeter).close();
        }
    }

    @Test
    public void testConcurrentAsyncRequestsTwoClients() throws Exception {
        SOAPService service = createService();
        Greeter g1 = createGreeter(service);
        Greeter g2 = createGreeter(service);
        try {
            List<Response<GreetMeResponse>> r1 = new ArrayList<>();
            List<Response<GreetMeResponse>> r2 = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                r1.add(g1.greetMeAsync("a" + i + ":" + delayFor(i)));
                r2.add(g2.greetMeAsync("b" + i + ":" + delayFor(i)));
            }
            for (int i = 0; i < REQUESTS; i++) {
                assertEquals("Hello a" + i, responseOf(r1.get(i)));
                assertEquals("Hello b" + i, responseOf(r2.get(i)));
            }
            assertSame("clients with the same decoupled address should share one destination",
                       decoupledDestination(g1), decoupledDestination(g2));
        } finally {
            ((Closeable)g1).close();
            ((Closeable)g2).close();
        }
    }

    /**
     * Closing one client must not stop the shared decoupled destination for the others,
     * whether or not the closed client is the one whose observer the destination holds
     * (that is always the client that registered last).
     */
    @Test
    public void testClosingOneClientDoesNotBreakOthers() throws Exception {
        SOAPService service = createService();
        Greeter g1 = createGreeter(service);
        Greeter g2 = createGreeter(service);
        Greeter g3 = createGreeter(service);
        try {
            assertEquals("Hello one", responseOf(g1.greetMeAsync("one")));
            assertEquals("Hello two", responseOf(g2.greetMeAsync("two")));
            assertEquals("Hello three", responseOf(g3.greetMeAsync("three")));

            ((Closeable)g1).close();
            assertEquals("Hello two again", responseOf(g2.greetMeAsync("two again")));
            assertEquals("Hello three again", responseOf(g3.greetMeAsync("three again")));

            ((Closeable)g3).close();
            assertEquals("Hello two last", responseOf(g2.greetMeAsync("two last")));
        } finally {
            ((Closeable)g2).close();
        }
    }

    private static String responseOf(Response<GreetMeResponse> response) throws Exception {
        return response.get(30, TimeUnit.SECONDS).getResponseType();
    }
}
