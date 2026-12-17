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

import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.PathSegment;
import org.apache.cxf.jaxrs.utils.HttpUtils;
import org.apache.cxf.jaxrs.utils.JAXRSUtils;

public class PathSegmentImpl implements PathSegment {

    private final String path;
    // The undecoded segment, kept only when the segment is decoded. Path and matrix
    // parameter delimiters (';', '=') must be found in the raw segment before decoding,
    // otherwise percent-encoded "%3B" or "%3D" would turn into live delimiters.
    private final String rawPath;

    public PathSegmentImpl(String path) {
        this(path, true);
    }

    public PathSegmentImpl(String path, boolean decode) {
        this.path = decode ? HttpUtils.pathDecode(path) : path;
        this.rawPath = decode ? path : null;
    }

    public MultivaluedMap<String, String> getMatrixParameters() {
        return rawPath == null
            ? JAXRSUtils.getMatrixParams(path, false)
            : JAXRSUtils.getMatrixParams(rawPath, true);
    }

    public String getPath() {
        String source = rawPath == null ? path : rawPath;
        int index = source.indexOf(';');
        String value = index != -1 ? source.substring(0, index) : source;
        if (value.startsWith("/")) {
            value = value.length() == 1 ? "" : value.substring(1);
        }
        return rawPath == null ? value : HttpUtils.pathDecode(value);
    }

    public String getOriginalPath() {
        return path;
    }

    public String getMatrixString() {
        int index = path.indexOf(';');
        if (index == -1) {
            return null;
        }
        return path.substring(index);
    }

    public String toString() {
        return path;
    }

}
