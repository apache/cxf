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
package org.apache.cxf.message;

import org.apache.cxf.Bus;
import org.apache.cxf.bus.extension.ExtensionManagerBus;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MessageImplTest {

    @Test
    public void testContextualPropertyKeysBeforeFirstLookup() {
        Message message = new MessageImpl();
        message.put("message.property", "value");

        // previously threw a NullPointerException as the cache wasn't built yet
        assertTrue(message.getContextualPropertyKeys().contains("message.property"));
    }

    @Test
    public void testContextualPropertyKeysAfterCacheReset() {
        Bus bus = new ExtensionManagerBus();
        bus.setProperty("bus.property", "value");
        Exchange exchange = new ExchangeImpl();
        Message message = new MessageImpl();
        message.setExchange(exchange);
        exchange.setInMessage(message);
        exchange.put(Bus.class, bus);
        assertTrue(message.getContextualPropertyKeys().contains("bus.property"));

        // replacing the Bus resets the message's cache
        exchange.put(Bus.class, new ExtensionManagerBus());

        assertFalse(message.getContextualPropertyKeys().contains("bus.property"));
    }
}
