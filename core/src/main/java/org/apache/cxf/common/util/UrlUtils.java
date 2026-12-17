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

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.Buffer;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.StringTokenizer;

/**
 * Utility class for decoding and encoding URLs
 *
 */
public final class UrlUtils {

    private static final int RADIX = 16;
    private static final byte ESCAPE_CHAR = '%';
    private static final byte PLUS_CHAR = '+';

    private UrlUtils() {

    }

    public static String urlEncode(String value) {
        return urlEncode(value, StandardCharsets.UTF_8.name());
    }

    public static String urlEncode(String value, String enc) {
        try {
            return URLEncoder.encode(value, enc);
        } catch (UnsupportedEncodingException ex) {
            throw new RuntimeException(ex);
        }
    }

    /**
     * Decodes using URLDecoder - use when queries or form post values are decoded
     * @param value value to decode
     * @param enc encoding
     */
    public static String urlDecode(String value, String enc) {
        return urlDecode(value, enc, false);
    }

    private static String urlDecode(String value, String enc, boolean isPath) {

        boolean needDecode = false;
        int escapesCount = 0;
        int i = 0;
        final int length = value.length();
        while (i < length) {
            char ch = value.charAt(i++);
            if (ch == ESCAPE_CHAR) {
                escapesCount += 1;
                i += 2;
                needDecode = true;
            } else if (!isPath && ch == PLUS_CHAR) {
                needDecode = true;
            }
        }
        if (needDecode) {
            final byte[] valueBytes = StringUtils.toBytes(value, enc);
            ByteBuffer in = ByteBuffer.wrap(valueBytes);
            ByteBuffer out = ByteBuffer.allocate(in.capacity() - (2 * escapesCount) + 1);
            while (in.hasRemaining()) {
                final int b = in.get();
                if (!isPath && b == PLUS_CHAR) {
                    out.put((byte) ' ');
                } else if (b == ESCAPE_CHAR) {
                    try {
                        final int u = digit16(in.get());
                        final int l = digit16(in.get());
                        out.put((byte) ((u << 4) + l));
                    } catch (final BufferUnderflowException e) {
                        throw new IllegalArgumentException(
                                "Invalid URL encoding: Incomplete trailing escape (%) pattern");
                    }
                } else {
                    out.put((byte) b);
                }
            }
            ((Buffer)out).flip();
            return Charset.forName(enc).decode(out).toString();
        }
        return value;
    }

    private static int digit16(final byte b) {
        final int i = Character.digit((char) b, RADIX);
        if (i == -1) {
            throw new IllegalArgumentException("Invalid URL encoding: not a valid digit (radix " + RADIX + "): " + b);
        }
        return i;
    }


    public static String urlDecode(String value) {
        return urlDecode(value, StandardCharsets.UTF_8.name());
    }

    /**
     * URL path segments may contain '+' symbols which should not be decoded into ' '
     * This method replaces '+' with %2B and delegates to URLDecoder
     * @param value value to decode
     */
    public static String pathDecode(String value) {
        return urlDecode(value, StandardCharsets.UTF_8.name(), true);
    }


    /**
     * Normalizes an already decoded URL path: empty and "." segments are collapsed and a
     * trailing '/' is kept. A path that has a ".." segment, a backslash or a NUL character
     * could resolve outside the location it names, so null is returned for it instead.
     * @param path decoded path, for example HttpServletRequest.getPathInfo()
     * @return the normalized path, always starting with '/', or null
     */
    public static String normalizePath(String path) {
        if (path == null || path.indexOf('\\') >= 0 || path.indexOf('\0') >= 0) {
            return null;
        }
        StringBuilder sb = new StringBuilder(path.length());
        for (String segment : path.split("/")) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if ("..".equals(segment)) {
                return null;
            }
            sb.append('/').append(segment);
        }
        if (sb.length() == 0 || path.endsWith("/")) {
            sb.append('/');
        }
        return sb.toString();
    }

    /**
     * Checks a raw (not yet decoded) URL path, which may carry matrix parameters and a query
     * string. Null is returned if the path part has a "." or ".." segment (also percent-encoded,
     * and also when followed by matrix parameters introduced by ';' or "%3B"), a backslash or a
     * NUL character (also percent-encoded). The query string is not checked.
     * <p>
     * Unlike {@link #normalizePath(String)}, which drops "." segments from a decoded path, this
     * method never rewrites the path: a path that passes is returned exactly as given, so the
     * value that was checked is the value that is used afterwards.
     * @param rawPath raw path, for example HttpServletRequest.getRequestURI(), optionally
     *        followed by a query string
     * @return the unchanged path, or null if it is null or not safe
     */
    public static String normalizeRawPath(String rawPath) {
        if (rawPath == null) {
            return null;
        }
        int q = rawPath.indexOf('?');
        String path = (q >= 0 ? rawPath.substring(0, q) : rawPath).toLowerCase(Locale.ROOT);
        if (path.indexOf('\\') >= 0 || path.indexOf('\0') >= 0
            || path.contains("%5c") || path.contains("%00")) {
            return null;
        }
        for (String segment : path.split("/")) {
            // a segment's name ends at the first matrix delimiter, ';' or its encoded form "%3b",
            // which some consumers (for example JAX-RS PathSegment decoding) also treat as one
            int sc = segment.indexOf(';');
            int esc = segment.indexOf("%3b");
            if (esc >= 0 && (sc < 0 || esc < sc)) {
                sc = esc;
            }
            String s = (sc >= 0 ? segment.substring(0, sc) : segment).replace("%2e", ".");
            if (".".equals(s) || "..".equals(s)) {
                return null;
            }
        }
        return rawPath;
    }

    /**
     * Create a map from String to String that represents the contents of the query
     * portion of a URL. For each x=y, x is the key and y is the value.
     * @param s the query part of the URI.
     * @return the map.
     */
    public static Map<String, String> parseQueryString(String s) {
        Map<String, String> ht = new HashMap<>();
        StringTokenizer st = new StringTokenizer(s, "&");
        while (st.hasMoreTokens()) {
            String pair = st.nextToken();
            int pos = pair.indexOf('=');
            if (pos == -1) {
                ht.put(pair.toLowerCase(), "");
            } else {
                ht.put(pair.substring(0, pos).toLowerCase(),
                       pair.substring(pos + 1));
            }
        }
        return ht;
    }

    /**
     * Return everything in the path up to the last slash in a URI.
     * @param baseURI
     * @return the trailing
     */
    public static String getStem(String baseURI) {
        int idx = baseURI.lastIndexOf('/');
        String result = baseURI;
        if (idx != -1) {
            result = baseURI.substring(0, idx);
        }
        return result;
    }


}
