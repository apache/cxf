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

package org.apache.cxf.common.jaxb;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.eclipse.persistence.internal.oxm.record.namespaces.MapNamespacePrefixMapper;

/**
 * The namespace prefix mapper for EclipseLink MOXy.
 */
public final class EclipseNamespaceMapper extends MapNamespacePrefixMapper implements ContextualNamespaceMapper {
    private String[] nsctxt;

    public EclipseNamespaceMapper(Map<String, String> nspref) {
        super(nspref);
    }

    @Override
    public String[] getPreDeclaredNamespaceUris() {
        String[] sup = super.getPreDeclaredNamespaceUris();
        if (nsctxt == null) {
            return sup;
        }
        List<String> s = new ArrayList<>(Arrays.asList(sup));
        for (int x = 1; x < nsctxt.length; x = x + 2) {
            s.remove(nsctxt[x]);
        }
        return s.toArray(new String[0]);
    }

    @Override
    public void setContextualNamespaceDecls(String[] contextualNamespaceDecls) {
        this.nsctxt = contextualNamespaceDecls;
    }

    @Override
    public String[] getContextualNamespaceDecls() {
        return nsctxt;
    }
}
