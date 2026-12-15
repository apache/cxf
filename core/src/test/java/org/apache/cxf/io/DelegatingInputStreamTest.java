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
package org.apache.cxf.io;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Stream;

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.helpers.IOUtils;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class DelegatingInputStreamTest {

    @Test
    public void testCacheInputDeletesTempFileWhenCopyFails() throws Exception {
        Path tmpDir = Files.createTempDirectory("cxf-delegating-input");
        Bus previous = BusFactory.getThreadDefaultBus(false);
        Bus bus = mock(Bus.class);
        when(bus.getProperty(CachedConstants.OUTPUT_DIRECTORY_BUS_PROP)).thenReturn(tmpDir.toString());
        when(bus.getProperty(CachedConstants.THRESHOLD_BUS_PROP)).thenReturn("8");
        BusFactory.setThreadDefaultBus(bus);
        try {
            byte[] data = new byte[200_000];
            for (int i = 0; i < data.length; i++) {
                data[i] = (byte)i;
            }
            FailingInputStream input = new FailingInputStream(data, 150_000);
            DelegatingInputStream delegating = new DelegatingInputStream(input);

            delegating.cacheInput();

            assertFalse("original stream should stay open after a failed copy", input.isClosed());
            try (Stream<Path> files = Files.list(tmpDir)) {
                assertEquals("temp file should be deleted when the copy fails", 0, files.count());
            }
            assertArrayEquals(Arrays.copyOfRange(data, 150_000, data.length),
                IOUtils.readBytesFromStream(delegating, -1));
            delegating.close();
        } finally {
            BusFactory.setThreadDefaultBus(previous);
            deleteRecursively(tmpDir);
        }
    }

    @Test
    public void testCacheInputCachesContentAndClosesOriginalStream() throws Exception {
        byte[] data = "cached content".getBytes(StandardCharsets.UTF_8);
        FailingInputStream input = new FailingInputStream(data, data.length + 1);
        DelegatingInputStream delegating = new DelegatingInputStream(input);

        delegating.cacheInput();

        assertTrue(input.isClosed());
        assertArrayEquals(data, IOUtils.readBytesFromStream(delegating, -1));
        delegating.close();
    }

    private static void deleteRecursively(Path dir) throws IOException {
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    private static final class FailingInputStream extends InputStream {
        private final byte[] data;
        private final int failAt;
        private int pos;
        private boolean failed;
        private boolean closed;

        FailingInputStream(byte[] data, int failAt) {
            this.data = data;
            this.failAt = failAt;
        }

        @Override
        public int read() throws IOException {
            if (closed) {
                throw new IOException("Stream closed");
            }
            if (pos == failAt && !failed) {
                failed = true;
                throw new IOException("read failed");
            }
            if (pos >= data.length) {
                return -1;
            }
            return data[pos++] & 0xff;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (closed) {
                throw new IOException("Stream closed");
            }
            if (len == 0) {
                return 0;
            }
            if (pos == failAt && !failed) {
                failed = true;
                throw new IOException("read failed");
            }
            if (pos >= data.length) {
                return -1;
            }
            int limit = failed ? data.length : Math.min(data.length, failAt);
            int n = Math.min(len, limit - pos);
            System.arraycopy(data, pos, b, off, n);
            pos += n;
            return n;
        }

        @Override
        public void close() {
            closed = true;
        }

        boolean isClosed() {
            return closed;
        }
    }
}
