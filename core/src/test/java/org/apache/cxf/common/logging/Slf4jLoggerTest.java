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
package org.apache.cxf.common.logging;

import java.lang.reflect.Field;
import java.util.logging.Level;

import org.slf4j.Logger;
import org.slf4j.spi.LocationAwareLogger;

import org.junit.Test;
import org.mockito.ArgumentMatchers;

import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class Slf4jLoggerTest {

    private static Slf4jLogger createLogger(Logger delegate) throws Exception {
        Slf4jLogger slf4jLogger = new Slf4jLogger(Slf4jLoggerTest.class.getName(), null);
        setField(slf4jLogger, "logger", delegate);
        setField(slf4jLogger, "locationAwareLogger",
                 delegate instanceof LocationAwareLogger ? (LocationAwareLogger)delegate : null);
        return slf4jLogger;
    }

    private static void setField(Slf4jLogger slf4jLogger, String name, Object value) throws Exception {
        Field field = Slf4jLogger.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(slf4jLogger, value);
    }

    @Test
    public void testFinerLoggedAtDebug() throws Exception {
        // a plain SLF4J logger, such as slf4j-simple, with debug but not trace enabled
        Logger delegate = mock(Logger.class);
        when(delegate.isDebugEnabled()).thenReturn(true);
        Slf4jLogger slf4jLogger = createLogger(delegate);

        assertTrue(slf4jLogger.isLoggable(Level.FINER));
        slf4jLogger.finer("finer message");

        verify(delegate).debug(eq("finer message"), ArgumentMatchers.<Throwable>isNull());
        verify(delegate, never()).trace(anyString(), ArgumentMatchers.<Throwable>any());
    }

    @Test
    public void testFinerLoggedAtDebugWithLocationAwareLogger() throws Exception {
        LocationAwareLogger delegate = mock(LocationAwareLogger.class);
        when(delegate.isDebugEnabled()).thenReturn(true);
        Slf4jLogger slf4jLogger = createLogger(delegate);

        slf4jLogger.finer("finer message");

        verify(delegate).log(isNull(), anyString(), eq(LocationAwareLogger.DEBUG_INT), eq("finer message"),
                             isNull(), isNull());
    }
}
