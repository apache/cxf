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
package org.apache.cxf.common.util;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class Base64OutputStreamTest {

    private static final byte[] DATA = "Hello, World!".getBytes(StandardCharsets.UTF_8);

    @Test
    public void testWriteSingleBytes() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        Base64OutputStream b64 = new Base64OutputStream(bos, false);
        for (byte b : DATA) {
            b64.write(b);
        }
        b64.flush();
        assertEquals(Base64.getEncoder().encodeToString(DATA), bos.toString(StandardCharsets.US_ASCII.name()));
    }

    @Test
    public void testWriteSingleByteUsesLowOrderBits() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        Base64OutputStream b64 = new Base64OutputStream(bos, false);
        b64.write(0x1FF);
        b64.flush();
        assertEquals(Base64.getEncoder().encodeToString(new byte[] {(byte)0xFF}),
                     bos.toString(StandardCharsets.US_ASCII.name()));
    }

    @Test
    public void testWriteWithOffset() throws Exception {
        byte[] buf = new byte[DATA.length + 4];
        System.arraycopy(DATA, 0, buf, 2, DATA.length);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        Base64OutputStream b64 = new Base64OutputStream(bos, false);
        // 13 bytes, so a remainder of 1 byte is buffered for the next write
        b64.write(buf, 2, DATA.length);
        b64.flush();
        assertEquals(Base64.getEncoder().encodeToString(DATA), bos.toString(StandardCharsets.US_ASCII.name()));
    }

    @Test
    public void testWriteChunksWithOffset() throws Exception {
        byte[] buf = new byte[DATA.length + 4];
        System.arraycopy(DATA, 0, buf, 2, DATA.length);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        Base64OutputStream b64 = new Base64OutputStream(bos, true);
        b64.write(buf, 2, 5);
        b64.write(buf, 7, 4);
        b64.write(buf, 11, DATA.length - 9);
        b64.flush();
        assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(DATA),
                     bos.toString(StandardCharsets.US_ASCII.name()));
    }
}
