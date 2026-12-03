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

import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.apache.cxf.Bus;
import org.apache.cxf.common.jaxb.EclipseNamespaceMapper;
import org.apache.cxf.common.jaxb.NamespaceMapper;
import org.apache.cxf.common.logging.LogUtils;

/**
 * Returns the namespace prefix mapper class for the JAXB runtime of a marshaller. The mappers are precompiled
 * ({@link NamespaceMapper} for the GlassFish JAXB runtime, {@link EclipseNamespaceMapper} for EclipseLink MOXy),
 * so no class is generated any more. The class keeps its name, as it is the default {@link NamespaceClassCreator}.
 */
public class NamespaceClassGenerator extends ClassGeneratorClassLoader implements NamespaceClassCreator {

    private static final Logger LOG = LogUtils.getL7dLogger(NamespaceClassGenerator.class);

    public NamespaceClassGenerator(Bus bus) {
        super(bus);
    }

    @Override
    public Class<?> createNamespaceWrapperClass(Class<?> mcls, Map<String, String> map) {
        return getNamespaceMapper(mcls);
    }

    static Class<?> getNamespaceMapper(Class<?> mcls) {
        if (!mcls.getName().contains("eclipse")) {
            return NamespaceMapper.class;
        }
        try {
            // EclipseNamespaceMapper extends a MOXy class and EclipseLink is an optional dependency of cxf-core,
            // so resolving it throws a NoClassDefFoundError when EclipseLink is not visible to cxf-core
            return EclipseNamespaceMapper.class;
        } catch (LinkageError ex) {
            LOG.log(Level.INFO, "Could not create a NamespaceMapper compatible with Marshaller class "
                + mcls.getName(), ex);
            return null;
        }
    }
}
