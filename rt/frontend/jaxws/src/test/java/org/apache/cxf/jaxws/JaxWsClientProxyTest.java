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

package org.apache.cxf.jaxws;

import java.util.HashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.soap.SOAPBinding;
import org.apache.cxf.interceptor.Fault;

import org.junit.Before;
import org.junit.Test;

import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

public class JaxWsClientProxyTest {
    private JaxWsClientProxy proxy;

    @Before
    public void setUp() {
        // A SOAPBinding whose SAAJ factories are unusable, as when no SAAJ implementation is available:
        // JaxWsClientProxy.createSoapFault() returns null
        final SOAPBinding binding = mock(SOAPBinding.class);
        proxy = mock(JaxWsClientProxy.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(binding).when(proxy).getBinding();
    }

    @Test
    public void testMapExceptionWhenSoapFaultCannotBeCreated() {
        final Fault fault = new Fault(new IllegalStateException("transport failed"));
        final Exception mapped = proxy.mapException(null, null, fault);
        assertThat(mapped, instanceOf(WebServiceException.class));
        assertThat(mapped.getCause(), sameInstance(fault));
    }

    @Test
    public void testAsyncCallCompletesWhenSoapFaultCannotBeCreated() throws Exception {
        // Same mapping as the callback created by JaxWsClientProxy.invokeAsync()
        final JaxWsClientProxy clientProxy = proxy;
        final JaxwsClientCallback<Object> callback = new JaxwsClientCallback<Object>(null, proxy) {
            @Override
            protected Throwable mapThrowable(Throwable t) {
                if (t instanceof Exception) {
                    t = clientProxy.mapException(null, null, (Exception)t);
                }
                return t;
            }
        };

        final Fault fault = new Fault(new IllegalStateException("transport failed"));
        callback.handleException(new HashMap<>(), fault);

        assertTrue(callback.isDone());
        final ExecutionException ex = assertThrows(ExecutionException.class,
            () -> callback.get(5, TimeUnit.SECONDS));
        assertThat(ex.getCause(), instanceOf(WebServiceException.class));
        assertThat(ex.getCause().getCause(), sameInstance(fault));
    }
}
