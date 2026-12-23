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
package org.apache.cxf.jaxrs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import org.apache.cxf.bus.managers.PhaseManagerImpl;
import org.apache.cxf.endpoint.Endpoint;
import org.apache.cxf.jaxrs.impl.MetadataMap;
import org.apache.cxf.jaxrs.model.ClassResourceInfo;
import org.apache.cxf.jaxrs.model.OperationResourceInfo;
import org.apache.cxf.jaxrs.model.URITemplate;
import org.apache.cxf.jaxrs.provider.ServerProviderFactory;
import org.apache.cxf.jaxrs.utils.ResourceUtils;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageContentsList;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.apache.cxf.service.Service;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class JAXRSInvokerTest {
    private static final String RESULT = "result";

    private final List<String> invoked = new ArrayList<>();
    private ServerProviderFactory providerFactory;
    private Message message;

    @Before
    public void setUp() {
        providerFactory = ServerProviderFactory.getInstance();
    }

    @Test
    public void testInvokeResourceMethod() throws Exception {
        assertEquals("rootGet", invoke("get", "/"));
        assertEquals(Collections.singletonList("root.get"), invoked);
        assertSelectedMethod(Root.class, "get");
    }

    @Test
    public void testInvokeSubResourceMethod() throws Exception {
        assertEquals("subGet", invoke("locate", "/get"));
        assertEquals(Arrays.asList("root.locate", "sub.get"), invoked);
        assertSelectedMethod(Sub.class, "get");
    }

    @Test
    public void testInvokeNestedSubResourceMethod() throws Exception {
        assertEquals("subGet", invoke("locate", "/nested/get"));
        assertEquals(Arrays.asList("root.locate", "sub.nested", "sub.get"), invoked);
        assertSelectedMethod(Sub.class, "get");
    }

    @Test
    public void testSubResourceMethodIsSelectedFromTheReturnedInstance() throws Exception {
        assertEquals("subGet", invoke("locateObject", "/get"));
        assertSelectedMethod(Sub.class, "get");
    }

    @Test
    public void testSubResourceMethodNotFound() throws Exception {
        assertEquals(404, ((Response)invoke("locate", "/unknown")).getStatus());
        assertEquals(Collections.singletonList("root.locate"), invoked);
    }

    @Test
    public void testNullSubResource() throws Exception {
        assertEquals(404, ((Response)invoke("locateNull", "/get")).getStatus());
    }

    @Test
    public void testRequestFilterRunsOnceBeforeSubResourceMethod() throws Exception {
        providerFactory.setUserProviders(Collections.singletonList(
            new TestFilter(context -> invoked.add("filter"))));

        assertEquals("subGet", invoke("locate", "/nested/get"));
        assertEquals(Arrays.asList("root.locate", "sub.nested", "filter", "sub.get"), invoked);
    }

    @Test
    public void testRequestFilterAbortsSubResourceMethod() throws Exception {
        providerFactory.setUserProviders(Collections.singletonList(
            new TestFilter(context -> context.abortWith(Response.status(403).build()))));

        assertEquals(403, ((Response)invoke("locate", "/get")).getStatus());
        assertEquals(Collections.singletonList("root.locate"), invoked);
    }

    private Object invoke(String rootMethod, String remainingPath) throws Exception {
        ClassResourceInfo cri = ResourceUtils.createClassResourceInfo(Root.class, Root.class, true, true);
        OperationResourceInfo ori =
            cri.getMethodDispatcher().getOperationResourceInfo(Root.class.getMethod(rootMethod));

        message = createMessage(ori, remainingPath);
        PhaseInterceptorChain chain = new PhaseInterceptorChain(new PhaseManagerImpl().getInPhases());
        chain.add(new InvokingInterceptor());
        message.setInterceptorChain(chain);
        chain.doIntercept(message);
        return ((MessageContentsList)message.getExchange().get(RESULT)).get(0);
    }

    private Message createMessage(OperationResourceInfo ori, String remainingPath) {
        Endpoint endpoint = mock(Endpoint.class);
        when(endpoint.get(ServerProviderFactory.class.getName())).thenReturn(providerFactory);

        Message m = new MessageImpl();
        Exchange exchange = new ExchangeImpl();
        exchange.setInMessage(m);
        m.setExchange(exchange);
        exchange.put(Endpoint.class, endpoint);
        exchange.put(Service.class,
                     new JAXRSServiceImpl(Collections.singletonList(ori.getClassResourceInfo())));
        exchange.put(OperationResourceInfo.class, ori);
        exchange.put(Message.ACCEPT_CONTENT_TYPE, Collections.singletonList(MediaType.WILDCARD_TYPE));

        m.put(Message.HTTP_REQUEST_METHOD, HttpMethod.GET);
        m.put("org.apache.cxf.resource.method", ori.getMethodToInvoke());
        MultivaluedMap<String, String> values = new MetadataMap<>();
        values.putSingle(URITemplate.FINAL_MATCH_GROUP, remainingPath);
        m.put(URITemplate.TEMPLATE_PARAMETERS, values);
        return m;
    }

    private void assertSelectedMethod(Class<?> cls, String name) throws Exception {
        assertSame(cls, message.getExchange().get(OperationResourceInfo.class)
            .getClassResourceInfo().getServiceClass());
        assertEquals(cls.getMethod(name),
            message.getExchange().get(OperationResourceInfo.class).getMethodToInvoke());
    }

    @Path("/")
    public static class Root {
        private final List<String> invoked;

        public Root(List<String> invoked) {
            this.invoked = invoked;
        }

        @GET
        public String get() {
            invoked.add("root.get");
            return "rootGet";
        }

        @Path("sub")
        public Sub locate() {
            invoked.add("root.locate");
            return new Sub(invoked);
        }

        @Path("object")
        public Object locateObject() {
            return new Sub(invoked);
        }

        @Path("null")
        public Sub locateNull() {
            return null;
        }
    }

    public static class Sub {
        private final List<String> invoked;

        public Sub(List<String> invoked) {
            this.invoked = invoked;
        }

        @GET
        @Path("get")
        public String get() {
            invoked.add("sub.get");
            return "subGet";
        }

        @Path("nested")
        public Sub nested() {
            invoked.add("sub.nested");
            return new Sub(invoked);
        }
    }

    private final class InvokingInterceptor extends AbstractPhaseInterceptor<Message> {
        InvokingInterceptor() {
            super(Phase.INVOKE);
        }

        @Override
        public void handleMessage(Message m) {
            m.getExchange().put(RESULT,
                new JAXRSInvoker().invoke(m.getExchange(), Collections.emptyList(), new Root(invoked)));
        }
    }

    private static final class TestFilter implements ContainerRequestFilter {
        private final Consumer<ContainerRequestContext> action;

        TestFilter(Consumer<ContainerRequestContext> action) {
            this.action = action;
        }

        @Override
        public void filter(ContainerRequestContext context) {
            action.accept(context);
        }
    }
}
