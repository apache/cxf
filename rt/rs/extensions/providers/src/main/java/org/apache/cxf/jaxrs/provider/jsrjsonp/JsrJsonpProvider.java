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
package org.apache.cxf.jaxrs.provider.jsrjsonp;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import jakarta.json.Json;
import jakarta.json.JsonException;
import jakarta.json.JsonReader;
import jakarta.json.JsonStructure;
import jakarta.json.JsonValue;
import jakarta.json.JsonWriter;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.MessageBodyWriter;
import jakarta.ws.rs.ext.Provider;
import org.apache.cxf.jaxrs.utils.ExceptionUtils;

/**
 * Entity provider for the Java API for JSON Processing: supports {@link JsonValue} and all its sub-types
 * ({@link jakarta.json.JsonStructure}, {@link jakarta.json.JsonObject}, {@link jakarta.json.JsonArray},
 * {@link jakarta.json.JsonString}, {@link jakarta.json.JsonNumber} as well as the {@link JsonValue#TRUE},
 * {@link JsonValue#FALSE} and {@link JsonValue#NULL} literals).
 */
@Produces({"application/json", "text/json", "application/*+json" })
@Consumes({"application/json", "text/json", "application/*+json" })
@Provider
public class JsrJsonpProvider implements MessageBodyReader<JsonValue>, MessageBodyWriter<JsonValue> {
    @Override
    public boolean isWriteable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
        return JsonValue.class.isAssignableFrom(type);
    }

    @Override
    public long getSize(JsonValue t, Class<?> type, Type genericType, Annotation[] annotations,
        MediaType mediaType) {

        return -1;
    }

    @Override
    public void writeTo(JsonValue t, Class<?> type, Type genericType, Annotation[] annotations,
        MediaType mediaType, MultivaluedMap<String, Object> httpHeaders, OutputStream entityStream)
        throws IOException, WebApplicationException {

        if (entityStream == null) {
            throw new IOException("Initialized OutputStream should be provided");
        }

        final String encoding = getEncoding(mediaType);
        final Charset charset = encoding != null ? Charset.forName(encoding) : StandardCharsets.UTF_8;
        try (JsonWriter writer = Json.createWriterFactory(null).createWriter(entityStream, charset)) {
            writer.write(t);
        }
    }

    @Override
    public boolean isReadable(Class<?> type, Type genericType, Annotation[] annotations, MediaType mediaType) {
        return JsonValue.class.isAssignableFrom(type);
    }

    @Override
    public JsonValue readFrom(Class<JsonValue> type, Type genericType, Annotation[] annotations,
        MediaType mediaType, MultivaluedMap<String, String> httpHeaders, InputStream entityStream)
        throws IOException, WebApplicationException {

        if (entityStream == null) {
            throw new IOException("Initialized InputStream should be provided");
        }

        final JsonValue value;
        try (JsonReader reader = createReader(entityStream, mediaType)) {
            if (JsonStructure.class.isAssignableFrom(type)) {
                // unchanged: JsonObject and JsonArray are not checked against the requested type, the
                // MicroProfile Rest Client for instance reads a JSON array for a Collection<JsonObject>
                return reader.read();
            }
            value = reader.readValue();
        } catch (JsonException | IllegalArgumentException ex) {
            throw ExceptionUtils.toBadRequestException(ex, null);
        }

        if (!type.isInstance(value)) {
            throw ExceptionUtils.toBadRequestException(new JsonException("Unexpected JSON value of type "
                + value.getValueType() + ", expected an instance of " + type.getName()), null);
        }
        return value;
    }

    /**
     * Uses the charset of the media type if present. Otherwise the JSON-P implementation detects the
     * encoding from the first bytes, which needs at least two of them: a shorter body, such as a single
     * digit number, is read as UTF-8, the default encoding of JSON (RFC 8259).
     */
    private JsonReader createReader(InputStream entityStream, MediaType mediaType) throws IOException {
        final String encoding = getEncoding(mediaType);
        if (encoding != null) {
            return Json.createReaderFactory(null).createReader(entityStream, Charset.forName(encoding));
        }

        final InputStream in = entityStream.markSupported() ? entityStream : new BufferedInputStream(entityStream);
        in.mark(2);
        final int length = in.readNBytes(2).length;
        in.reset();
        if (length < 2) {
            return Json.createReaderFactory(null).createReader(in, StandardCharsets.UTF_8);
        }
        return Json.createReader(in);
    }

    private String getEncoding(MediaType mediaType) {
        return mediaType != null ? mediaType.getParameters().get(MediaType.CHARSET_PARAMETER) : null;
    }
}
