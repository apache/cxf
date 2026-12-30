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
package org.apache.cxf.ext.logging;

import java.util.Collections;

import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Sensitive element names are literal names, also if they contain regular expression characters. */
public class MaskSensitiveElementNamesTest {

    @Test
    public void dollarSignInJson() {
        assertEquals("{\"$token\": \"XXX\", \"token\": \"b\"}",
            mask("$token", "application/json", "{\"$token\": \"a\", \"token\": \"b\"}"));
    }

    @Test
    public void dollarSignInJsonArray() {
        assertEquals("{\"$token\": [\"X\",\"X\",\"X\"]}",
            mask("$token", "application/json", "{\"$token\": [\"a\",\"b\"]}"));
    }

    @Test
    public void backslashInJson() {
        assertEquals("{\"a\\\\b\": \"XXX\"}", mask("a\\\\b", "application/json", "{\"a\\\\b\": \"secret\"}"));
    }

    @Test
    public void dotInXml() {
        assertEquals("<r><user.pin>XXX</user.pin><user-pin>1</user-pin></r>",
            mask("user.pin", "application/xml", "<r><user.pin>1</user.pin><user-pin>1</user-pin></r>"));
    }

    private static String mask(String elementName, String contentType, String content) {
        MaskSensitiveHelper helper = new MaskSensitiveHelper();
        helper.addSensitiveElementNames(Collections.singleton(elementName));
        Message message = new MessageImpl();
        message.put(Message.CONTENT_TYPE, contentType);
        return helper.maskSensitiveElements(message, content);
    }
}
