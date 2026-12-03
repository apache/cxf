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

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.apache.cxf.Bus;
import org.apache.cxf.bus.extension.ExtensionManagerBus;
import org.apache.cxf.common.jaxb.EclipseNamespaceMapper;
import org.apache.cxf.common.jaxb.NamespaceMapper;
import org.eclipse.persistence.oxm.XMLMarshaller;
import org.glassfish.jaxb.runtime.v2.runtime.MarshallerImpl;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class NamespaceClassCreatorTest {
    private static final Map<String, String> PREFIXES = Map.of("urn:a", "a");

    private Bus bus;
    private final Map<String, byte[]> generated = new HashMap<>();

    @Before
    public void setUp() {
        bus = new ExtensionManagerBus();
        bus.setExtension((GeneratedClassClassLoaderCapture)generated::put, GeneratedClassClassLoaderCapture.class);
    }

    @After
    public void tearDown() {
        bus.shutdown(true);
    }

    @Test
    public void testGeneratorUsesPrecompiledMapperForGlassFish() {
        Class<?> cls = new NamespaceClassGenerator(bus).createNamespaceWrapperClass(MarshallerImpl.class, PREFIXES);

        assertSame(NamespaceMapper.class, cls);
        assertTrue("No class should be generated: " + generated.keySet(), generated.isEmpty());
    }

    @Test
    public void testLoaderFindsMapperForGlassFish() {
        Object mapper = new ClassLoaderProxyService(new GeneratedNamespaceClassLoader(bus))
            .createNamespaceWrapperInstance(MarshallerImpl.class, PREFIXES);

        assertEquals(NamespaceMapper.class, mapper.getClass());
        NamespaceMapper nsMapper = (NamespaceMapper)mapper;
        assertEquals("a", nsMapper.getPreferredPrefix("urn:a", "ns1", false));
        assertEquals("ns1", nsMapper.getPreferredPrefix("urn:b", "ns1", false));
        String[] decls = {"a", "urn:a"};
        nsMapper.setContextualNamespaceDecls(decls);
        assertArrayEquals(decls, nsMapper.getContextualNamespaceDecls());
    }

    @Test
    public void testPrecompiledMapperForEclipseLinkMoxy() {
        Class<?> cls = new NamespaceClassGenerator(bus).createNamespaceWrapperClass(XMLMarshaller.class, PREFIXES);
        assertSame(EclipseNamespaceMapper.class, cls);
        assertTrue("No class should be generated: " + generated.keySet(), generated.isEmpty());

        Object mapper = new ClassLoaderProxyService(new GeneratedNamespaceClassLoader(bus))
            .createNamespaceWrapperInstance(XMLMarshaller.class, Map.of("urn:a", "a", "urn:b", "b"));
        EclipseNamespaceMapper nsMapper = (EclipseNamespaceMapper)mapper;
        assertEquals("a", nsMapper.getPreferredPrefix("urn:a", "ns1", false));
        assertEquals(Set.of("urn:a", "urn:b"), Set.of(nsMapper.getPreDeclaredNamespaceUris()));

        // the namespaces declared by the context are not declared again
        nsMapper.setContextualNamespaceDecls(new String[] {"a", "urn:a"});
        assertEquals(Set.of("urn:b"), Set.of(nsMapper.getPreDeclaredNamespaceUris()));
    }

    @Test
    public void testNoMapperForEclipseLinkMoxyWithoutEclipseLink() throws Exception {
        ClassLoader loader = new WithoutEclipseLinkClassLoader(NamespaceClassCreatorTest.class.getClassLoader());
        Method getNamespaceMapper = loader.loadClass(NamespaceClassGenerator.class.getName())
            .getDeclaredMethod("getNamespaceMapper", Class.class);
        getNamespaceMapper.setAccessible(true);

        assertNull(getNamespaceMapper.invoke(null, XMLMarshaller.class));
        assertSame(NamespaceMapper.class, getNamespaceMapper.invoke(null, MarshallerImpl.class));
    }

    @Test
    public void testNoMapperClass() {
        assertNull(new ClassLoaderProxyService((mcls, map) -> null)
            .createNamespaceWrapperInstance(MarshallerImpl.class, PREFIXES));
    }

    /**
     * Defines NamespaceClassGenerator and EclipseNamespaceMapper itself and hides EclipseLink, as when EclipseLink
     * is not visible to cxf-core.
     */
    private static final class WithoutEclipseLinkClassLoader extends ClassLoader {
        WithoutEclipseLinkClassLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                if (name.startsWith("org.eclipse.persistence.")) {
                    throw new ClassNotFoundException(name);
                }
                if (!name.equals(NamespaceClassGenerator.class.getName())
                    && !name.equals(EclipseNamespaceMapper.class.getName())) {
                    return super.loadClass(name, resolve);
                }
                Class<?> cls = findLoadedClass(name);
                if (cls == null) {
                    try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                        byte[] bytes = in.readAllBytes();
                        cls = defineClass(name, bytes, 0, bytes.length);
                    } catch (IOException ex) {
                        throw new ClassNotFoundException(name, ex);
                    }
                }
                return cls;
            }
        }
    }
}
