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

package org.apache.cxf.common.spi;

import java.util.Collections;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.apache.cxf.common.jaxb.NamespaceMapper;
import org.apache.cxf.common.util.ReflectionUtil;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class ClassLoaderProxyServiceTest {
    private static final Map<String, String> PREFIXES = Collections.singletonMap("urn:a", "a");

    @Test
    public void testNoMapperClassIsNotAWarning() {
        Logger log = Logger.getLogger(ClassLoaderProxyService.class.getName());
        LogRecord[] warning = new LogRecord[1];
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord r) {
                if (r.getLevel().intValue() >= Level.WARNING.intValue()) {
                    warning[0] = r;
                }
            }
            @Override
            public void flush() {
            }
            @Override
            public void close() {
            }
        };
        log.addHandler(handler);
        try {
            assertNull(new ClassLoaderProxyService((mcls, map) -> null)
                .createNamespaceWrapperInstance(Object.class, PREFIXES));
            assertNull(warning[0] == null ? null : warning[0].getMessage(), warning[0]);
        } finally {
            log.removeHandler(handler);
        }
    }

    @Test
    public void testPrecompiledMapperHasTheMethodTheDataBindingCalls() throws Exception {
        // DataWriterImpl calls setContextualNamespaceDecls(String[]) by reflection
        NamespaceMapper mapper = new NamespaceMapper(PREFIXES);
        String[] decls = {"a", "urn:a"};
        assertNotNull(ReflectionUtil.getDeclaredMethod(NamespaceMapper.class, "setContextualNamespaceDecls",
                                                       new Class<?>[] {String[].class}));
        ReflectionUtil.getDeclaredMethod(NamespaceMapper.class, "setContextualNamespaceDecls",
                                         new Class<?>[] {String[].class}).invoke(mapper, new Object[] {decls});
        assertArrayEquals(decls, mapper.getContextualNamespaceDecls());
    }
}
