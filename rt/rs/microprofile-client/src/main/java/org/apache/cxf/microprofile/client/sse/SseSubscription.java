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

import java.util.LinkedList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;


import javax.ws.rs.sse.InboundSseEvent;

import org.apache.cxf.common.logging.LogUtils;
import org.apache.cxf.common.util.SystemPropertyAction;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;

public class SseSubscription implements Subscription {

    private static final Logger LOG = LogUtils.getL7dLogger(SseSubscription.class);

    // a negative size configured through the system property behaves like 0, as it always did
    private static final int DEFAULT_BUFFER_SIZE = Math.max(0,
        SystemPropertyAction.getInteger("org.apache.cxf.microprofile.client.sse.bufferSize", 256));
    private final SsePublisher publisher;
    private final Subscriber<? super InboundSseEvent> subscriber;
    private final AtomicLong requested = new AtomicLong();
    private final AtomicLong delivered = new AtomicLong();
    private final AtomicBoolean completed = new AtomicBoolean();
    private final AtomicBoolean canceled = new AtomicBoolean();
    private final AtomicBoolean terminated = new AtomicBoolean();
    private final AtomicReference<Throwable> error = new AtomicReference<>();
    private final AtomicInteger wip = new AtomicInteger();
    //CHECKSTYLE:OFF
    private final LinkedList<InboundSseEvent> buffer = new LinkedList<>();
    //CHECKSTYLE:ON
    private final AtomicInteger bufferSize = new AtomicInteger(DEFAULT_BUFFER_SIZE);

    SseSubscription(SsePublisher publisher, Subscriber<? super InboundSseEvent> subscriber) {
        this.publisher = publisher;
        this.subscriber = subscriber;
    }

    @Override
    public void request(long n) {
        if (canceled.get()) {
            return;
        }
        if (n < 1) {
            rejectRequest(new IllegalArgumentException("Only positive values may be requested - passed-in " + n));
            return;
        }
        // rule 3.17: demand of Long.MAX_VALUE or more is treated as unbounded instead of overflowing
        requested.accumulateAndGet(n, (current, add) -> current + add < 0 ? Long.MAX_VALUE : current + add);
        drain();
    }

    @Override
    public void cancel() {
        canceled.set(true);
        if (publisher != null) {
            publisher.removeSubscription(this);
        }
    }

    void fireSubscribe() {
        subscriber.onSubscribe(this);
    }

    void fireEvent(InboundSseEvent event) {
        if (completed.get() || canceled.get()) {
            return;
        }
        // Always go through the buffer: delivery happens only in drain(), which is never executed
        // concurrently, so an event can neither be delivered twice nor overtake a buffered one.
        buffer(event);
        drain();
    }

    void fireError(Throwable t) {
        // a completed stream stays completed, e.g. when closing the event stream fails after complete()
        if (!completed.get() && error.compareAndSet(null, t)) {
            complete();
        }
    }

    /**
     * Signals an invalid request(n). Rule 3.9 requires onError even when the stream has already
     * completed but its terminal signal is still pending behind buffered events.
     */
    private void rejectRequest(Throwable t) {
        if (!terminated.get() && error.compareAndSet(null, t)) {
            complete();
        }
    }

    /**
     * Delivers buffered events as long as there is outstanding demand and signals the terminal
     * event once the stream is completed (or failed). Only one thread drains at a time; a thread
     * that finds a drain in progress just records that there is more work, so the draining thread
     * loops again. This also bounds the recursion of onNext -> request -> onNext.
     */
    private void drain() {
        if (wip.getAndIncrement() != 0) {
            return;
        }
        int missed = 1;
        do {
            while (!canceled.get() && error.get() == null && delivered.get() < requested.get()) {
                final InboundSseEvent bufferedEvent;
                synchronized (buffer) {
                    bufferedEvent = buffer.pollFirst();
                    if (bufferedEvent == null) {
                        break;
                    }
                    // counted under the buffer lock so buffer() sees a consistent outstanding demand
                    delivered.incrementAndGet();
                }
                signal(() -> subscriber.onNext(bufferedEvent));
            }
            if (completed.get() && !canceled.get()) {
                final Throwable t = error.get();
                if (t != null) {
                    if (terminated.compareAndSet(false, true)) {
                        signal(() -> subscriber.onError(t));
                    }
                } else if (isBufferEmpty() && terminated.compareAndSet(false, true)) {
                    signal(subscriber::onComplete);
                }
            }
            missed = wip.addAndGet(-missed);
        } while (missed != 0);
    }

    /**
     * Calls the subscriber. A subscriber must not throw (rule 2.13); if it does anyway, the subscription
     * is cancelled and the problem logged instead of leaving the drain loop, which would otherwise never
     * run again and silently stop the stream.
     */
    private void signal(Runnable signal) {
        try {
            signal.run();
        } catch (VirtualMachineError e) {
            // OutOfMemoryError, StackOverflowError, ...: nothing sensible to recover here, but do not
            // leave a subscription behind that looks active and can never signal again
            cancel();
            throw e;
        } catch (RuntimeException | Error e) {
            LOG.log(Level.WARNING, "The subscriber " + subscriber + " failed, cancelling its SSE subscription", e);
            cancel();
        }
    }

    private boolean isBufferEmpty() {
        synchronized (buffer) {
            return buffer.isEmpty();
        }
    }

    void setBufferSize(int newSize) {
        if (newSize < 0) {
            throw new IllegalArgumentException("The buffer size must not be negative - passed-in " + newSize);
        }
        bufferSize.set(newSize);
    }

    /**
     * Queues an event for {@link #drain()}. The buffer size limit only applies to events nobody
     * has requested yet: events covered by outstanding demand are never dropped, as they would
     * have been delivered right away without being buffered.
     * <p>
     * With unbounded demand (request(Long.MAX_VALUE)) the limit therefore never applies. If the
     * subscriber requests from its own thread, that thread drains while the reader only buffers, so
     * a subscriber slower than the event stream lets the buffer grow; bounded demand keeps it in check.
     */
    private void buffer(InboundSseEvent event) {
        synchronized (buffer) {
            buffer.addLast(event);
            final long outstanding = Math.max(0L, requested.get() - delivered.get());
            if (buffer.size() - outstanding > bufferSize.get()) {
                // drop the oldest event nobody has requested yet, the requested ones come first in the buffer
                buffer.remove((int) outstanding);
            }
        }
    }

    static boolean isActive(SseSubscription subscription) {
        return !subscription.completed.get() && !subscription.canceled.get();
    }

    void complete() {
        completed.set(true);
        drain();
    }
}