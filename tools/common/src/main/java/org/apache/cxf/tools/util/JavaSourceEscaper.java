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

package org.apache.cxf.tools.util;

/**
 * Escaping for values taken from a WSDL, WADL or other contract and written
 * into generated Java source. Such values must never be able to change the
 * structure of the generated code.
 * <p>
 * The shared {@link #INSTANCE} is available to every Velocity template as
 * {@code $esc}, e.g. {@code new QName("$esc.literal($service.Namespace)", ...)}.
 */
public final class JavaSourceEscaper {
    public static final JavaSourceEscaper INSTANCE = new JavaSourceEscaper();

    private JavaSourceEscaper() {
    }

    /**
     * Make sure documentation text cannot terminate the enclosing comment block.
     * Unicode escapes are neutralized as well since the compiler translates them
     * before lexing.
     */
    public static String escapeJavaDocContent(String s) {
        if (s == null || s.indexOf("\\u") == -1 && s.indexOf("*/") == -1) {
            return s;
        }
        return s.replace("\\u", "&#92;u").replace("*/", "*&#47;");
    }

    /**
     * Escape a value so that it can be embedded between double quotes in a Java
     * string literal. Backslashes are escaped first, so a backslash-u sequence in
     * the input can no longer form a unicode escape (the compiler translates those
     * before lexing). Line terminators and other control characters, which are not
     * allowed or not visible inside a literal, become escape sequences.
     */
    public static String escapeStringLiteral(String s) {
        if (s == null) {
            return null;
        }
        StringBuilder sb = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            final String replacement;
            switch (c) {
            case '\\':
                replacement = "\\\\";
                break;
            case '"':
                replacement = "\\\"";
                break;
            case '\n':
                replacement = "\\n";
                break;
            case '\r':
                replacement = "\\r";
                break;
            case '\t':
                replacement = "\\t";
                break;
            default:
                replacement = c < 0x20 || c == 0x7f ? String.format("\\%03o", (int)c) : null;
            }
            if (replacement != null) {
                if (sb == null) {
                    sb = new StringBuilder(s.length() + 16).append(s, 0, i);
                }
                sb.append(replacement);
            } else if (sb != null) {
                sb.append(c);
            }
        }
        return sb == null ? s : sb.toString();
    }

    /**
     * Template helper: {@code "$esc.literal($value)"}. A null value renders as an
     * empty string.
     */
    public String literal(Object value) {
        return value == null ? "" : escapeStringLiteral(value.toString());
    }
}
