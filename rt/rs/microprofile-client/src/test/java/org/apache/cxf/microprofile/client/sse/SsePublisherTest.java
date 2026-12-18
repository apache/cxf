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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import jakarta.ws.rs.sse.InboundSseEvent;
import org.reactivestreams.Subscriber;
import org.reactivestreams.Subscription;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SsePublisherTest {

    @Test
    public void testMultilineDataAndComment() {
        List<InboundSseEvent> events = publish(": first line\n"
            + ":second line\n"
            + "event: name\n"
            + "data: {\n"
            + "data:   \"a\": 1\n"
            + "data: }\n"
            + "\n"
            + "data: single\n"
            + "\n");

        assertEquals(2, events.size());
        assertEquals("first line\nsecond line", events.get(0).getComment());
        assertEquals("name", events.get(0).getName());
        assertEquals("{\n  \"a\": 1\n}", events.get(0).readData());
        assertEquals("single", events.get(1).readData());
    }

    private static List<InboundSseEvent> publish(String stream) {
        SsePublisher publisher = new SsePublisher(
            new ByteArrayInputStream(stream.getBytes(StandardCharsets.UTF_8)), Runnable::run, null);
        CollectingSubscriber subscriber = new CollectingSubscriber();
        publisher.subscribe(subscriber);
        assertTrue(subscriber.completed);
        return subscriber.events;
    }

    private static final class CollectingSubscriber implements Subscriber<InboundSseEvent> {
        private final List<InboundSseEvent> events = new ArrayList<>();
        private boolean completed;

        @Override
        public void onSubscribe(Subscription s) {
            s.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(InboundSseEvent event) {
            events.add(event);
        }

        @Override
        public void onError(Throwable t) {
            throw new AssertionError(t);
        }

        @Override
        public void onComplete() {
            completed = true;
        }
    }
}
