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
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import jakarta.xml.ws.AsyncHandler;
import jakarta.xml.ws.Response;
import jakarta.xml.ws.WebServiceException;
import org.apache.cxf.message.MessageImpl;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertThrows;

public class JaxwsClientCallbackTest {
    private Map<String, Object> ctx;
    private JaxwsClientCallback<String> callback;
    private AsyncHandler<String> handler;
    private ScheduledExecutorService executor;
    
    @Before
    public void setUp() {
        executor = Executors.newSingleThreadScheduledExecutor();
        handler = new AsyncHandler<String>() {
            @Override
            public void handleResponse(Response<String> res) {
            }
        };
        
        callback = new JaxwsClientCallback<String>(handler, null);
        ctx = new HashMap<String, Object>();
    }
    
    @After
    public void tearDown() throws Exception {
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }
    
    @Test
    public void testHandleResponseCallback() throws Exception {
        final CyclicBarrier barrier = new CyclicBarrier(2);

        Object[] result = new Object[0];
        schedule(barrier, () -> callback.handleResponse(ctx, result));
        barrier.await(5, TimeUnit.SECONDS);
        
        assertThat(callback.get(), equalTo(result));
        assertThat(callback.get(10, TimeUnit.MILLISECONDS), equalTo(result));
        assertThat(callback.isCancelled(), equalTo(false));
        assertThat(callback.isDone(), equalTo(true));
    }
    
    @Test
    public void testGetResponseContextOnSuccessCallback() throws Exception {
        final CyclicBarrier barrier = new CyclicBarrier(2);

        Object[] result = new Object[0];
        schedule(barrier, () -> callback.handleResponse(ctx, result));
        barrier.await(5, TimeUnit.SECONDS);
        
        assertThat(callback.getResponseContext(), equalTo(ctx));
        assertThat(callback.get(), equalTo(result));
        assertThat(callback.get(10, TimeUnit.MILLISECONDS), equalTo(result));
        assertThat(callback.isCancelled(), equalTo(false));
        assertThat(callback.isDone(), equalTo(true));
    }
    
    @Test
    public void testHandleExceptionCallback() throws Exception {
        final CyclicBarrier barrier = new CyclicBarrier(1);
        schedule(barrier, () -> callback.handleException(ctx, new RuntimeException()));

        assertThrows(ExecutionException.class, () -> callback.get());
        assertThrows(ExecutionException.class, () -> callback.get(10, TimeUnit.MILLISECONDS));
        assertThat(callback.isCancelled(), equalTo(false));
        assertThat(callback.isDone(), equalTo(true));
    }

    @Test
    public void testGetResponseContextOnExceptionCallback() throws Exception {
        final CyclicBarrier barrier = new CyclicBarrier(1);
        schedule(barrier, () -> callback.handleException(ctx, new RuntimeException()));

        assertThrows(ExecutionException.class, () -> callback.getResponseContext());
        assertThat(callback.isCancelled(), equalTo(false));
        assertThat(callback.isDone(), equalTo(true));
    }

    @Test
    public void testHandleCancellationCallback() throws Exception {
        final CyclicBarrier barrier = new CyclicBarrier(2);
        schedule(barrier, () -> callback.cancel(true));
        barrier.await(5, TimeUnit.SECONDS);

        assertThrows(InterruptedException.class, () -> callback.get());
        assertThrows(InterruptedException.class, () -> callback.get(10, TimeUnit.MILLISECONDS));
        assertThat(callback.isCancelled(), equalTo(true));
        assertThat(callback.isDone(), equalTo(true));
    }
    

    @Test
    public void testHandleCancellationCallbackWhenStarted() throws Exception {
        callback.start(new MessageImpl());
        assertThat(callback.cancel(true), equalTo(false));
        assertThat(callback.isCancelled(), equalTo(false));
        assertThat(callback.isDone(), equalTo(false));
    }

    @Test
    public void testGetResponseContextOnCancellationCallback() throws Exception {
        final CyclicBarrier barrier = new CyclicBarrier(1);
        schedule(barrier, () -> callback.cancel(true));

        assertThrows(InterruptedException.class, () -> callback.getResponseContext());
        assertThat(callback.isCancelled(), equalTo(true));
        assertThat(callback.isDone(), equalTo(true));
    }
    
    @Test(expected = TimeoutException.class)
    public void testTimeout() throws Exception {
        callback.get(10, TimeUnit.MILLISECONDS);
    }

    @Test
    public void testHandleResponseCallbackThrows() throws Exception {
        final RuntimeException handlerException = new RuntimeException("handler failed");
        useThrowingHandler(handlerException);

        final CyclicBarrier barrier = new CyclicBarrier(2);
        Object[] result = new Object[0];
        // Callers invoke handleException() if handleResponse() throws
        schedule(barrier, () -> {
            try {
                callback.handleResponse(ctx, result);
            } catch (Throwable t) {
                callback.handleException(ctx, t);
            }
        });
        barrier.await(5, TimeUnit.SECONDS);

        ExecutionException ex = assertThrows(ExecutionException.class, () -> callback.get(5, TimeUnit.SECONDS));
        assertThat(ex.getCause(), sameInstance(handlerException));
        assertThat(handlerException.getSuppressed().length, equalTo(0));
        assertThrows(ExecutionException.class, () -> callback.get());
        assertThat(callback.isCancelled(), equalTo(false));
        assertThat(callback.isDone(), equalTo(true));
    }

    @Test
    public void testHandleExceptionCallbackThrows() throws Exception {
        final RuntimeException handlerException = new RuntimeException("handler failed");
        useThrowingHandler(handlerException);

        final RuntimeException cause = new RuntimeException("invocation failed");
        final CyclicBarrier barrier = new CyclicBarrier(2);
        schedule(barrier, () -> callback.handleException(ctx, cause));
        barrier.await(5, TimeUnit.SECONDS);

        ExecutionException ex = assertThrows(ExecutionException.class, () -> callback.get(5, TimeUnit.SECONDS));
        assertThat(ex.getCause(), sameInstance(cause));
        assertThat(cause.getSuppressed(), equalTo(new Throwable[] {handlerException}));
        assertThat(callback.isCancelled(), equalTo(false));
        assertThat(callback.isDone(), equalTo(true));
    }

    @Test
    public void testHandleExceptionMapThrowableThrows() throws Exception {
        final RuntimeException mappingException = new WebServiceException("mapping failed");
        callback = new JaxwsClientCallback<String>(handler, null) {
            @Override
            protected Throwable mapThrowable(Throwable t) {
                throw mappingException;
            }
        };

        final RuntimeException cause = new RuntimeException("invocation failed");
        final CyclicBarrier barrier = new CyclicBarrier(2);
        schedule(barrier, () -> callback.handleException(ctx, cause));
        barrier.await(5, TimeUnit.SECONDS);

        // The future has to complete even if mapping the exception fails
        ExecutionException ex = assertThrows(ExecutionException.class, () -> callback.get(5, TimeUnit.SECONDS));
        assertThat(ex.getCause(), sameInstance(cause));
        assertThat(cause.getSuppressed(), equalTo(new Throwable[] {mappingException}));
        assertThat(callback.isCancelled(), equalTo(false));
        assertThat(callback.isDone(), equalTo(true));
    }

    private void useThrowingHandler(final RuntimeException handlerException) {
        handler = new AsyncHandler<String>() {
            @Override
            public void handleResponse(Response<String> res) {
                throw handlerException;
            }
        };
        callback = new JaxwsClientCallback<String>(handler, null);
    }

    private void schedule(CyclicBarrier barrier, Runnable runnable) {
        executor.schedule(() -> {
            barrier.await(5, TimeUnit.SECONDS);
            runnable.run();
            return null;
        }, 100, TimeUnit.MILLISECONDS);
    }
}
