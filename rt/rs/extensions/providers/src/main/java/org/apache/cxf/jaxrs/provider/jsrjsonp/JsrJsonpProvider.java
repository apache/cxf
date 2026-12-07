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
import org.apache.cxf.jaxrs.utils.HttpUtils;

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
    // the JSON-P implementations read up to four bytes to detect the encoding
    private static final int ENCODING_DETECTION_BYTES = 4;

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

        final String encoding = mediaType != null
            ? HttpUtils.getSetEncoding(mediaType, httpHeaders, StandardCharsets.UTF_8.name())
            : StandardCharsets.UTF_8.name();
        final Charset charset = Charset.forName(encoding);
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

        try (JsonReader reader = createReader(entityStream, mediaType)) {
            if (JsonStructure.class.isAssignableFrom(type)) {
                // unchanged: JsonObject and JsonArray are not checked against the requested type, the
                // MicroProfile Rest Client for instance reads a JSON array for a Collection<JsonObject>
                return reader.read();
            }
            return type.cast(reader.readValue());
        } catch (JsonException | IllegalArgumentException | IllegalStateException | ClassCastException ex) {
            throw ExceptionUtils.toBadRequestException(ex, null);
        }
    }

    /**
     * Uses the charset of the media type if present and supported. Otherwise the JSON-P implementation
     * detects the encoding; if it cannot (a body shorter than the bytes needed for the detection, such
     * as a single digit number), the body is read as UTF-8, the default encoding of JSON (RFC 8259).
     */
    private JsonReader createReader(InputStream entityStream, MediaType mediaType) throws IOException {
        final String encoding = mediaType != null ? HttpUtils.getEncoding(mediaType, null) : null;
        if (isSupported(encoding)) {
            return Json.createReaderFactory(null).createReader(entityStream, Charset.forName(encoding));
        }

        final InputStream in = entityStream.markSupported() ? entityStream : new BufferedInputStream(entityStream);
        in.mark(ENCODING_DETECTION_BYTES);
        try {
            return Json.createReader(in);
        } catch (final JsonException ex) {
            in.reset();
            return Json.createReaderFactory(null).createReader(in, StandardCharsets.UTF_8);
        }
    }

    private boolean isSupported(String encoding) {
        try {
            return encoding != null && Charset.isSupported(encoding);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
