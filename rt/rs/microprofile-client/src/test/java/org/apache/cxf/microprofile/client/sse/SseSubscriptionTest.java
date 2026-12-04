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
package org.apache.cxf.microprofile.client.sse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import jakarta.ws.rs.core.GenericType;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.sse.InboundSseEvent;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;


public class SseSubscriptionTest {

    private static final String COMPLETE = "COMPLETE";

    @Test
    public void testRequestNWithDefaultBuffer() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);

        sseSubscription.fireSubscribe();
        assertEquals(sseSubscription, mockSubscriber.subscription);

        sseSubscription.fireEvent(new MockInboundSseEvent(1));
        sseSubscription.fireEvent(new MockInboundSseEvent(2));

        sseSubscription.request(2);
        assertEquals(2, mockSubscriber.receivedEvents.size());
        assertEquals("1", mockSubscriber.receivedEvents.get(0).readData());
        assertEquals("2", mockSubscriber.receivedEvents.get(1).readData());

        sseSubscription.request(1);
        sseSubscription.fireEvent(new MockInboundSseEvent(3));
        sseSubscription.fireEvent(new MockInboundSseEvent(4));
        assertEquals(3, mockSubscriber.receivedEvents.size());
        assertEquals("3", mockSubscriber.receivedEvents.get(2).readData());
    }

    @Test
    public void testRequestNWithNoBuffer() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.setBufferSize(0);

        sseSubscription.fireSubscribe();
        assertEquals(sseSubscription, mockSubscriber.subscription);

        sseSubscription.fireEvent(new MockInboundSseEvent(1));
        sseSubscription.fireEvent(new MockInboundSseEvent(2));

        sseSubscription.request(2);
        assertEquals(0, mockSubscriber.receivedEvents.size());

        sseSubscription.fireEvent(new MockInboundSseEvent(3));
        sseSubscription.fireEvent(new MockInboundSseEvent(4));
        sseSubscription.fireEvent(new MockInboundSseEvent(5));
        assertEquals(2, mockSubscriber.receivedEvents.size());
        assertEquals("3", mockSubscriber.receivedEvents.get(0).readData());
        assertEquals("4", mockSubscriber.receivedEvents.get(1).readData());
    }

    @Test
    public void testBufferOverlowsFIFO() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.setBufferSize(8);
        for (int i = 0; i < 64; i++) {
            sseSubscription.fireEvent(new MockInboundSseEvent(i));
        }
        sseSubscription.request(2);
        assertEquals(2, mockSubscriber.receivedEvents.size());
        assertEquals("56", mockSubscriber.receivedEvents.get(0).readData());
        assertEquals("57", mockSubscriber.receivedEvents.get(1).readData());

    }

    @Test
    public void testCompleteAfterBufferedEventsAreRequested() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.fireSubscribe();

        sseSubscription.fireEvent(new MockInboundSseEvent(1));
        sseSubscription.fireEvent(new MockInboundSseEvent(2));
        sseSubscription.complete();
        assertFalse(mockSubscriber.complete);

        sseSubscription.request(2);
        assertEquals(2, mockSubscriber.receivedEvents.size());
        assertTrue(mockSubscriber.complete);
    }

    @Test
    public void testUnboundedDemandDoesNotOverflow() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.setBufferSize(0);
        sseSubscription.fireSubscribe();

        sseSubscription.request(Long.MAX_VALUE);
        sseSubscription.request(Long.MAX_VALUE);
        sseSubscription.fireEvent(new MockInboundSseEvent(1));
        sseSubscription.fireEvent(new MockInboundSseEvent(2));
        assertEquals(2, mockSubscriber.receivedEvents.size());
    }

    @Test
    public void testRequestedEventsAreNotDroppedWithNoBuffer() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.setBufferSize(0);
        sseSubscription.fireSubscribe();

        sseSubscription.request(10);
        for (int i = 0; i < 3; i++) {
            sseSubscription.fireEvent(new MockInboundSseEvent(i));
        }
        sseSubscription.complete();
        assertEquals(3, mockSubscriber.receivedEvents.size());
        assertTrue(mockSubscriber.complete);
    }

    @Test
    public void testThrowingSubscriberCancelsTheSubscription() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber() {
            @Override
            public void onNext(InboundSseEvent t) {
                super.onNext(t);
                throw new IllegalStateException("subscriber failure");
            }
        };
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.fireSubscribe();

        sseSubscription.request(10);
        sseSubscription.fireEvent(new MockInboundSseEvent(1));
        assertFalse(SseSubscription.isActive(sseSubscription));

        sseSubscription.fireEvent(new MockInboundSseEvent(2));
        sseSubscription.complete();
        assertEquals(1, mockSubscriber.receivedEvents.size());
        assertFalse(mockSubscriber.complete);
    }

    @Test
    public void testNegativeBufferSizeBehavesLikeNoBuffer() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.setBufferSize(-1);
        sseSubscription.fireSubscribe();

        sseSubscription.fireEvent(new MockInboundSseEvent(1));
        sseSubscription.request(1);
        sseSubscription.fireEvent(new MockInboundSseEvent(2));
        assertEquals(1, mockSubscriber.receivedEvents.size());
        assertEquals("2", mockSubscriber.receivedEvents.get(0).readData());
    }

    @Test
    public void testVirtualMachineErrorCancelsTheSubscription() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber() {
            @Override
            public void onNext(InboundSseEvent t) {
                throw new StackOverflowError();
            }
        };
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.fireSubscribe();
        sseSubscription.request(1);
        try {
            sseSubscription.fireEvent(new MockInboundSseEvent(1));
            fail("StackOverflowError expected");
        } catch (StackOverflowError expected) {
            assertFalse(SseSubscription.isActive(sseSubscription));
        }
    }

    @Test
    public void testErrorAfterCompleteKeepsTheCompletedStream() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.fireSubscribe();

        sseSubscription.fireEvent(new MockInboundSseEvent(1));
        sseSubscription.fireEvent(new MockInboundSseEvent(2));
        sseSubscription.complete();
        // e.g. closing the event stream failed after it was read completely
        sseSubscription.fireError(new IOException("close failed"));
        sseSubscription.request(2);

        assertEquals(2, mockSubscriber.receivedEvents.size());
        assertTrue(mockSubscriber.complete);
        assertNull(mockSubscriber.throwable);
    }

    @Test
    public void testNonPositiveRequestAfterCompleteWithBufferedEventsSignalsError() throws Exception {
        MockSubscriber mockSubscriber = new MockSubscriber();
        SseSubscription sseSubscription = new SseSubscription(null, mockSubscriber);
        sseSubscription.fireSubscribe();

        sseSubscription.fireEvent(new MockInboundSseEvent(1));
        sseSubscription.complete();
        sseSubscription.request(0);
        assertTrue(mockSubscriber.throwable instanceof IllegalArgumentException);
        assertFalse(mockSubscriber.complete);
    }

    /**
     * The reader thread fires events while the subscriber requests them one by one from another thread,
     * as in the reactive streams TCK test required_createPublisher3MustProduceAStreamOfExactly3Elements.
     * Every event must arrive exactly once and in order, followed by onComplete.
     */
    @Test
    public void testConcurrentEventsAndRequests() throws Exception {
        final ExecutorService reader = Executors.newSingleThreadExecutor();
        try {
            for (int iteration = 0; iteration < 2000; iteration++) {
                final BlockingQueue<Object> received = new LinkedBlockingQueue<>();
                final SseSubscription sseSubscription = new SseSubscription(null, new Subscriber<InboundSseEvent>() {
                    @Override
                    public void onSubscribe(Subscription s) {
                        // the test requests through sseSubscription directly
                    }

                    @Override
                    public void onNext(InboundSseEvent event) {
                        received.add(event.readData());
                    }

                    @Override
                    public void onError(Throwable t) {
                        received.add(t);
                    }

                    @Override
                    public void onComplete() {
                        received.add(COMPLETE);
                    }
                });
                sseSubscription.fireSubscribe();

                final CyclicBarrier barrier = new CyclicBarrier(2);
                final Future<?> events = reader.submit(() -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    for (int i = 0; i < 3; i++) {
                        sseSubscription.fireEvent(new MockInboundSseEvent(i));
                    }
                    sseSubscription.complete();
                    return null;
                });
                barrier.await(5, TimeUnit.SECONDS);

                for (int i = 0; i < 3; i++) {
                    sseSubscription.request(1);
                    assertEquals("iteration " + iteration, Integer.toString(i), received.poll(5, TimeUnit.SECONDS));
                }
                // completion needs no demand
                assertEquals("iteration " + iteration, COMPLETE, received.poll(5, TimeUnit.SECONDS));
                events.get(5, TimeUnit.SECONDS);
                assertNull("iteration " + iteration, received.poll());
            }
        } finally {
            reader.shutdownNow();
        }
    }

    class MockSubscriber implements Subscriber<InboundSseEvent> {

        Subscription subscription;
        List<InboundSseEvent> receivedEvents = new ArrayList<>();
        Throwable throwable;
        boolean complete;

        @Override
        public void onSubscribe(Subscription s) {
            subscription = s;
        }

        @Override
        public void onNext(InboundSseEvent t) {
            receivedEvents.add(t);
        }

        @Override
        public void onError(Throwable t) {
            throwable = t;
        }

        @Override
        public void onComplete() {
            complete = true;
        }
    }
    class MockInboundSseEvent implements InboundSseEvent {

        String data;

        MockInboundSseEvent(int i) {
            data = Integer.toString(i);
        }

        @Override
        public String getComment() {
            // no-op
            return null;
        }

        @Override
        public String getId() {
            // no-op
            return null;
        }

        @Override
        public String getName() {
            // no-op
            return null;
        }

        @Override
        public long getReconnectDelay() {
            // no-op
            return 0;
        }

        @Override
        public boolean isReconnectDelaySet() {
            // no-op
            return false;
        }

        @Override
        public boolean isEmpty() {
            // no-op
            return false;
        }

        @Override
        public String readData() {
            return data;
        }

        @Override
        public <T> T readData(Class<T> arg0) {
            // no-op
            return null;
        }

        @Override
        public <T> T readData(GenericType<T> arg0) {
            // no-op
            return null;
        }

        @Override
        public <T> T readData(Class<T> arg0, MediaType arg1) {
            // no-op
            return null;
        }

        @Override
        public <T> T readData(GenericType<T> arg0, MediaType arg1) {
            // no-op
            return null;
        }
    }
}