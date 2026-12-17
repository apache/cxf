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

package org.apache.cxf.systest.http2.netty;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;
import io.netty.util.ResourceLeakDetector;

import org.junit.rules.ExternalResource;

import static org.junit.Assert.fail;

/**
 * Runs a test class with Netty's PARANOID leak detection enabled and fails the class if Netty
 * reports any leaked buffer (a "LEAK:" record logged by {@link ResourceLeakDetector}) while it runs.
 * Intended to be used as a {@code @ClassRule}, so that the check runs once the servers have been
 * stopped (CXF-9126).
 */
public class NettyLeakDetectionRule extends ExternalResource {
    private static final String LEAK_PREFIX = "LEAK:";

    private final List<String> leaks = new CopyOnWriteArrayList<>();
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord logRecord) {
            String message = logRecord.getMessage();
            if (message != null && message.startsWith(LEAK_PREFIX)) {
                leaks.add(message);
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    // Keep a strong reference, java.util.logging only holds loggers weakly
    private Logger logger;
    private ResourceLeakDetector.Level previousLevel;

    @Override
    protected void before() {
        previousLevel = ResourceLeakDetector.getLevel();
        ResourceLeakDetector.setLevel(ResourceLeakDetector.Level.PARANOID);
        logger = Logger.getLogger(ResourceLeakDetector.class.getName());
        handler.setLevel(Level.ALL);
        logger.addHandler(handler);
    }

    @Override
    protected void after() {
        try {
            reportCollectedLeaks();
            if (!leaks.isEmpty()) {
                fail("Netty reported " + leaks.size() + " leaked buffer(s):\n" + String.join("\n\n", leaks));
            }
        } finally {
            logger.removeHandler(handler);
            ResourceLeakDetector.setLevel(previousLevel);
        }
    }

    /**
     * Netty only reports a leak once the leaked buffer has been garbage collected, and only when a
     * later buffer is allocated. Encourage a collection, then allocate buffers so that the leak
     * detector reports anything that has been collected without being released.
     */
    private static void reportCollectedLeaks() {
        for (int i = 0; i < 5; i++) {
            System.gc();
            try {
                Thread.sleep(100L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            ByteBuf direct = ByteBufAllocator.DEFAULT.directBuffer(1);
            direct.release();
            ByteBuf heap = ByteBufAllocator.DEFAULT.heapBuffer(1);
            heap.release();
        }
    }
}
