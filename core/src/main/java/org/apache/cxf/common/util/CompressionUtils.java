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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

public final class CompressionUtils {
    // Guards against decompression-bomb style inputs that expand to an unbounded size on the heap
    public static final long DEFAULT_MAX_INFLATED_SIZE =
        SystemPropertyAction.getInteger("org.apache.cxf.compression-max-inflated-size", 10 * 1024 * 1024);

    private static final int MIN_DEFLATE_BUFFER_SIZE = 64;

    private CompressionUtils() {

    }
    public static InputStream inflate(byte[] deflatedToken)
        throws DataFormatException {
        return inflate(deflatedToken, true);
    }
    public static InputStream inflate(byte[] deflatedToken, boolean nowrap)
        throws DataFormatException {
        return inflate(deflatedToken, nowrap, DEFAULT_MAX_INFLATED_SIZE);
    }
    public static InputStream inflate(byte[] deflatedToken, boolean nowrap, long maxInflatedSize)
        throws DataFormatException {
        Inflater inflater = new Inflater(nowrap);
        try {
            return inflate(inflater, deflatedToken, maxInflatedSize);
        } finally {
            // release the native zlib memory now rather than when the Inflater is garbage collected
            inflater.end();
        }
    }

    private static InputStream inflate(Inflater inflater, byte[] deflatedToken, long maxInflatedSize)
        throws DataFormatException {
        inflater.setInput(deflatedToken);

        byte[] buffer = new byte[deflatedToken.length];
        int inflateLen;
        long totalInflated = 0;
        ByteArrayOutputStream inflatedToken = new ByteArrayOutputStream();
        while (!inflater.finished()) {
            inflateLen = inflater.inflate(buffer, 0, deflatedToken.length);
            if (inflateLen == 0 && !inflater.finished()) {
                if (inflater.needsInput()) {
                    throw new DataFormatException("Inflater can not inflate all the token bytes");
                }
                break;
            }

            totalInflated += inflateLen;
            if (totalInflated > maxInflatedSize) {
                throw new DataFormatException("Inflated data exceeds the maximum allowed size of "
                    + maxInflatedSize + " bytes");
            }

            inflatedToken.write(buffer, 0, inflateLen);
        }

        return new ByteArrayInputStream(inflatedToken.toByteArray());
    }

    public static byte[] deflate(byte[] tokenBytes) {
        return deflate(tokenBytes, true);
    }

    public static byte[] deflate(byte[] tokenBytes, boolean nowrap) {
        return deflate(tokenBytes, Deflater.DEFLATED, nowrap);
    }

    public static byte[] deflate(byte[] tokenBytes, int level, boolean nowrap) {
        Deflater compresser = new Deflater(level, nowrap);
        try {
            compresser.setInput(tokenBytes);
            compresser.finish();

            // a buffer of twice the input size holds the whole stream in one call, except for very small
            // inputs where the fixed overhead of the deflate stream is larger, so keep deflating until finished
            int tokenBytesLength = tokenBytes.length;
            int bufferSize = Math.max(Math.addExact(tokenBytesLength, tokenBytesLength), MIN_DEFLATE_BUFFER_SIZE);
            byte[] buffer = new byte[bufferSize];
            ByteArrayOutputStream deflatedToken = new ByteArrayOutputStream();
            while (!compresser.finished()) {
                int compressedDataLength = compresser.deflate(buffer);
                // deflate can return 0 before the stream is finished, so keep going until finished()
                if (compressedDataLength > 0) {
                    deflatedToken.write(buffer, 0, compressedDataLength);
                }
            }
            return deflatedToken.toByteArray();
        } finally {
            // release the native zlib memory now rather than when the Deflater is garbage collected
            compresser.end();
        }
    }
}
