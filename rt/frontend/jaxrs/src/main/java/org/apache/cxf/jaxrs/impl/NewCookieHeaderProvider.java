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

package org.apache.cxf.jaxrs.impl;

import java.util.Date;
import java.util.Locale;

import jakarta.ws.rs.core.Cookie;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.ext.RuntimeDelegate.HeaderDelegate;
import org.apache.cxf.common.util.StringUtils;
import org.apache.cxf.jaxrs.utils.HttpUtils;

public class NewCookieHeaderProvider implements HeaderDelegate<NewCookie> {

    private static final String VERSION = "Version";
    private static final String PATH = "Path";
    private static final String DOMAIN = "Domain";
    private static final String MAX_AGE = "Max-Age";
    private static final String COMMENT = "Comment";
    private static final String SECURE = "Secure";
    private static final String EXPIRES = "Expires";
    private static final String HTTP_ONLY = "HttpOnly";
    private static final String SAME_SITE = "SameSite";

    /** from RFC 2068, token special case characters */

    private static final String TSPECIALS_PATH = "\"()<>@,;:\\[]?={} \t";
    private static final String TSPECIALS_ALL = TSPECIALS_PATH + "/";
    private static final String DOUBLE_QUOTE = "\"";

    public NewCookie fromString(String c) {

        if (c == null) {
            throw new IllegalArgumentException("SetCookie value can not be null");
        }

        String name = null;
        String value = null;
        String path = null;
        String domain = null;
        String comment = null;
        int maxAge = NewCookie.DEFAULT_MAX_AGE;
        boolean isSecure = false;
        Date expires = null;
        boolean httpOnly = false;
        int version = Cookie.DEFAULT_VERSION;
        NewCookie.SameSite sameSite = null;

        String[] tokens = c.split(";");
        for (String token : tokens) {
            String theToken = token.trim();
            if (theToken.isEmpty()) {
                continue;
            }

            int sepIndex = theToken.indexOf('=');
            String paramName = sepIndex != -1 ? theToken.substring(0, sepIndex) : theToken;
            String paramValue = null;

            if (sepIndex == theToken.length() - 1) {
                paramValue = "";
            } else if (sepIndex != -1) {
                paramValue = theToken.substring(sepIndex + 1);
            }

            if (paramValue != null) {
                paramValue = stripQuotes(paramValue);
            }

            if (name == null) {
                // The first segment is always the cookie's name=value pair, whatever its name
                // (RFC 6265, section 5.2); the segments after it are attributes, and unknown ones are ignored
                name = paramName;
                value = paramValue;
            } else if (paramName.equalsIgnoreCase(MAX_AGE)) {
                maxAge = Integer.parseInt(paramValue);
            } else if (paramName.equalsIgnoreCase(PATH)) {
                path = paramValue;
            } else if (paramName.equalsIgnoreCase(DOMAIN)) {
                domain = paramValue;
            } else if (paramName.equalsIgnoreCase(COMMENT)) {
                comment = paramValue;
            } else if (paramName.equalsIgnoreCase(SECURE)) {
                isSecure = true;
            } else if (paramName.equalsIgnoreCase(EXPIRES)) {
                expires = HttpUtils.getHttpDate(paramValue);
            } else if (paramName.equalsIgnoreCase(HTTP_ONLY)) {
                httpOnly = true;
            } else if (paramName.equalsIgnoreCase(VERSION)) {
                version = Integer.parseInt(paramValue);
            } else if (paramName.equalsIgnoreCase(SAME_SITE)) {
                sameSite = toSameSite(paramValue);
            }
        }

        if (name == null || value == null) {
            throw new IllegalArgumentException("Set-Cookie is malformed : " + c);
        }

        return new NewCookie(name, value, path, domain, version, comment, maxAge, expires, isSecure, httpOnly,
                             sameSite);
    }

    @Override
    public String toString(NewCookie value) {

        if (null == value) {
            throw new NullPointerException("Null cookie input");
        }

        StringBuilder sb = new StringBuilder();
        sb.append(removeIllegalChars(value.getName())).append('=').append(maybeQuoteAll(value.getValue()));
        if (value.getComment() != null) {
            sb.append(';').append(COMMENT).append('=').append(maybeQuoteAll(value.getComment()));
        }
        if (value.getDomain() != null) {
            sb.append(';').append(DOMAIN).append('=').append(maybeQuoteAll(value.getDomain()));
        }
        if (value.getMaxAge() != -1) {
            sb.append(';').append(MAX_AGE).append('=').append(value.getMaxAge());
        }
        if (value.getPath() != null) {
            sb.append(';').append(PATH).append('=').append(maybeQuotePath(value.getPath()));
        }
        if (value.getExpiry() != null) {
            sb.append(';').append(EXPIRES).append('=').append(HttpUtils.toHttpDate(value.getExpiry()));
        }
        if (value.isSecure()) {
            sb.append(';').append(SECURE);
        }
        if (value.isHttpOnly()) {
            sb.append(';').append(HTTP_ONLY);
        }
        if (value.getSameSite() != null) {
            String sameSite = StringUtils.capitalize(value.getSameSite().name().toLowerCase(Locale.ROOT));
            sb.append(';').append(SAME_SITE).append('=').append(sameSite);
        }
        sb.append(';').append(VERSION).append('=').append(value.getVersion());
        return sb.toString();

    }

    /**
     * Matches the SameSite attribute value case-insensitively; an unrecognized value is ignored,
     * as the RFC 6265bis draft specifies.
     */
    private static NewCookie.SameSite toSameSite(String attributeValue) {
        for (NewCookie.SameSite sameSite : NewCookie.SameSite.values()) {
            if (sameSite.name().equalsIgnoreCase(attributeValue)) {
                return sameSite;
            }
        }
        return null;
    }

    /**
     * Append the input value string to the given buffer, wrapping it with
     * quotes if need be.
     *
     * @param value
     * @return String
     */
    static String maybeQuote(String tSpecials, String value) {
        String theValue = removeIllegalChars(value);
        if (needsQuote(tSpecials, theValue)) {
            StringBuilder buff = new StringBuilder();
            buff.append('"');
            if (theValue != null) {
                buff.append(theValue);
            }
            buff.append('"');
            return buff.toString();
        }
        return theValue;
    }

    /**
     * Removes the characters a cookie name, value or attribute can not carry. The RFC 6265
     * cookie-octet excludes a double quote, a semicolon, a backslash and the control characters,
     * and the quoted form it allows has no escape sequence, so one of them in a value ends the
     * value and makes the rest of it further Set-Cookie attributes or another cookie. A pair of
     * quotes already wrapping the value is kept, as that is the quoted form.
     */
    static String removeIllegalChars(String value) {
        if (value == null) {
            return null;
        }
        final int len = value.length();
        boolean quoted = len > 1 && '"' == value.charAt(0) && '"' == value.charAt(len - 1);
        int start = quoted ? 1 : 0;
        int end = quoted ? len - 1 : len;
        StringBuilder sb = null;
        for (int i = start; i < end; i++) {
            char c = value.charAt(i);
            if ('"' == c || ';' == c || '\\' == c || c < 0x20 || c == 0x7f) {
                if (sb == null) {
                    sb = new StringBuilder(len).append(value, 0, i);
                }
            } else if (sb != null) {
                sb.append(c);
            }
        }
        if (sb == null) {
            return value;
        }
        if (quoted) {
            sb.append('"');
        }
        return sb.toString();
    }
    static String maybeQuoteAll(String value) {
        return maybeQuote(TSPECIALS_ALL, value);
    }
    static String maybeQuotePath(String value) {
        return maybeQuote(TSPECIALS_PATH, value);
    }

    /**
     * Return true if the string contains special characters that need to be
     * quoted.
     *
     * @param value
     * @return boolean
     */
    static boolean needsQuote(String tSpecials, String value) {
        if (null == value) {
            return true;
        }
        int len = value.length();
        if (0 == len) {
            return true;
        }
        if ('"' == value.charAt(0) && '"' == value.charAt(len - 1)) {
            // already wrapped with quotes
            return false;
        }

        for (int i = 0; i < len; i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c >= 0x7f || tSpecials.indexOf(c) != -1) {
                return true;
            }
        }
        return false;
    }

    static String stripQuotes(String paramValue) {
        if (paramValue.startsWith(DOUBLE_QUOTE)
            && paramValue.endsWith(DOUBLE_QUOTE) && paramValue.length() > 1) {
            paramValue = paramValue.substring(1, paramValue.length() - 1);
        }
        return paramValue;
    }
}
