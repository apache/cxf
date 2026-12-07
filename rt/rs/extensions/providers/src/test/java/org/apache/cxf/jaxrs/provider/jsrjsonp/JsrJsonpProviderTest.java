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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonStructure;
import jakarta.json.JsonValue;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.MessageBodyWriter;
import org.apache.cxf.bus.extension.ExtensionManagerBus;
import org.apache.cxf.jaxrs.impl.MetadataMap;
import org.apache.cxf.jaxrs.provider.ProviderFactory;
import org.apache.cxf.jaxrs.provider.ServerProviderFactory;
import org.apache.cxf.jaxrs.provider.jsrjsonb.JsrJsonbProvider;
import org.apache.cxf.message.MessageImpl;

import org.junit.Before;
import org.junit.Test;

import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.fail;

public class JsrJsonpProviderTest {
    private JsrJsonpProvider provider;

    @Before
    public void setUp() {
        provider = new JsrJsonpProvider();
    }

    @Test(expected = IOException.class)
    public void testReadWithNullStream() throws Exception {
        readFrom(JsonStructure.class, null);
    }

    @Test
    public void testGetSizeReturnsMinusOne() throws Exception {
        assertThat(provider.getSize(null, JsonStructure.class, null, null, null),
            equalTo(-1L));
    }

    @Test
    public void testReadableTypes() throws Exception {
        assertThat(provider.isReadable(JsonArray.class, null, null, null),
            equalTo(true));
        assertThat(provider.isReadable(JsonStructure.class, null, null, null),
            equalTo(true));
        assertThat(provider.isReadable(JsonObject.class, null, null, null),
            equalTo(true));
        assertThat(provider.isReadable(JsonValue.class, null, null, null),
            equalTo(true));
        assertThat(provider.isReadable(JsonString.class, null, null, null),
            equalTo(true));
        assertThat(provider.isReadable(JsonNumber.class, null, null, null),
            equalTo(true));
        assertThat(provider.isReadable(String.class, null, null, null),
            equalTo(false));
    }

    @Test
    public void testWritableTypes() throws Exception {
        assertThat(provider.isWriteable(JsonArray.class, null, null, null),
            equalTo(true));
        assertThat(provider.isWriteable(JsonStructure.class, null, null, null),
            equalTo(true));
        assertThat(provider.isWriteable(JsonObject.class, null, null, null),
            equalTo(true));
        assertThat(provider.isWriteable(JsonValue.class, null, null, null),
            equalTo(true));
        assertThat(provider.isWriteable(JsonString.class, null, null, null),
            equalTo(true));
        assertThat(provider.isWriteable(JsonNumber.class, null, null, null),
            equalTo(true));
        assertThat(provider.isWriteable(JsonValue.TRUE.getClass(), null, null, null),
            equalTo(true));
        assertThat(provider.isWriteable(String.class, null, null, null),
            equalTo(false));
    }

    @Test(expected = IOException.class)
    public void testWriteWithNullStream() throws Exception {
        final JsonObject obj = Json.createObjectBuilder()
            .add("firstName", "Tom")
            .add("lastName", "Tommyknocker")
            .build();

        provider.writeTo(obj, JsonObject.class, null, null, null, null, null);
    }

    @Test
    public void testReadMalformedJson() throws Exception {
        byte[] bytes = "junk".getBytes();

        try {
            readFrom(JsonStructure.class, new ByteArrayInputStream(bytes));
            fail("400 BAD REQUEST is expected");
        } catch (WebApplicationException ex) {
            assertThat(ex.getResponse().getStatus(),
                equalTo(Response.Status.BAD_REQUEST.getStatusCode()));
        }
    }

    @Test
    public void testReadJsonObject() throws Exception {
        final StringWriter writer = new StringWriter();

        Json.createGenerator(writer)
            .writeStartObject()
            .write("firstName", "Tom")
            .write("lastName", "Tommyknocker")
            .writeEnd()
            .close();

        final String str = writer.toString();
        writer.close();

        final JsonStructure obj = read(JsonStructure.class, str);

        assertThat(obj, instanceOf(JsonObject.class));
        assertThat(((JsonObject)obj).getString("firstName"), equalTo("Tom"));
        assertThat(((JsonObject)obj).getString("lastName"), equalTo("Tommyknocker"));
    }

    @Test
    public void testReadJsonArray() throws Exception {
        final StringWriter writer = new StringWriter();

        Json.createGenerator(writer)
            .writeStartArray()
            .write("Tom")
            .write("Tommyknocker")
            .writeEnd()
            .close();

        final JsonStructure obj = read(JsonStructure.class, writer.toString());

        assertThat(obj, instanceOf(JsonArray.class));
        assertThat(((JsonArray)obj).getString(0), equalTo("Tom"));
        assertThat(((JsonArray)obj).getString(1), equalTo("Tommyknocker"));
        assertThat(((JsonArray)obj).size(), equalTo(2));
    }

    @Test
    public void testWriteJsonObject() throws Exception {
        final JsonObject obj = Json.createObjectBuilder()
            .add("firstName", "Tom")
            .add("lastName", "Tommyknocker")
            .build();

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        provider.writeTo(obj, JsonStructure.class, null, null, null, null, out);
        out.close();

        assertThat(new String(out.toByteArray()),
            equalTo("{\"firstName\":\"Tom\",\"lastName\":\"Tommyknocker\"}"));
    }

    @Test
    public void testWriteJsonArray() throws Exception {
        final JsonArray obj = Json.createArrayBuilder()
            .add(
                Json.createObjectBuilder()
                    .add("firstName", "Tom")
                    .add("lastName", "Tommyknocker")
            )
            .add(
                Json.createObjectBuilder()
                    .add("firstName", "Bob")
                    .add("lastName", "Bobbyknocker")
            )
            .build();

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        provider.writeTo(obj, JsonStructure.class, null, null, null, null, out);
        out.close();

        assertThat(new String(out.toByteArray()),
            equalTo("[{\"firstName\":\"Tom\",\"lastName\":\"Tommyknocker\"},"
                    + "{\"firstName\":\"Bob\",\"lastName\":\"Bobbyknocker\"}]"));
    }

    @Test
    public void testReadJsonString() throws Exception {
        final JsonString value = read(JsonString.class, "\"Tom\"");
        assertThat(value.getString(), equalTo("Tom"));
    }

    @Test
    public void testReadJsonStringAsJsonValue() throws Exception {
        final JsonValue value = read(JsonValue.class, "\"Tom\"");
        assertThat(value, instanceOf(JsonString.class));
        assertThat(((JsonString)value).getString(), equalTo("Tom"));
    }

    @Test
    public void testReadJsonNumber() throws Exception {
        final JsonNumber value = read(JsonNumber.class, "42");
        assertThat(value.intValue(), equalTo(42));
    }

    @Test
    public void testReadSingleDigitJsonNumber() throws Exception {
        final JsonNumber value = read(JsonNumber.class, "7");
        assertThat(value.intValue(), equalTo(7));
    }

    @Test
    public void testReadWithCharset() throws Exception {
        final MediaType mediaType = MediaType.APPLICATION_JSON_TYPE.withCharset(StandardCharsets.UTF_16.name());
        final JsonValue value = readFrom(JsonString.class, mediaType,
            new ByteArrayInputStream("\"T\u00f6m\"".getBytes(StandardCharsets.UTF_16)));
        assertThat(((JsonString)value).getString(), equalTo("T\u00f6m"));
    }

    @Test
    public void testReadJsonDecimalNumber() throws Exception {
        final JsonNumber value = read(JsonNumber.class, "-1.5e3");
        assertThat(value.doubleValue(), equalTo(-1500d));
    }

    @Test
    public void testReadJsonLiterals() throws Exception {
        assertThat(read(JsonValue.class, "true"), equalTo(JsonValue.TRUE));
        assertThat(read(JsonValue.class, "false"), equalTo(JsonValue.FALSE));
        assertThat(read(JsonValue.class, "null"), equalTo(JsonValue.NULL));
    }

    @Test
    public void testReadJsonObjectAsJsonValue() throws Exception {
        final JsonValue value = read(JsonValue.class, "{\"firstName\":\"Tom\"}");
        assertThat(value, instanceOf(JsonObject.class));
        assertThat(((JsonObject)value).getString("firstName"), equalTo("Tom"));
    }

    @Test
    public void testReadJsonArrayAsJsonValue() throws Exception {
        final JsonValue value = read(JsonValue.class, "[1,\"Tom\",null]");
        assertThat(value, instanceOf(JsonArray.class));
        assertThat(((JsonArray)value).size(), equalTo(3));
        assertThat(((JsonArray)value).getInt(0), equalTo(1));
        assertThat(((JsonArray)value).getString(1), equalTo("Tom"));
        assertThat(((JsonArray)value).isNull(2), equalTo(true));
    }

    @Test
    public void testReadMismatchedScalarType() throws Exception {
        assertBadRequest(JsonString.class, "42");
        assertBadRequest(JsonNumber.class, "\"Tom\"");
        assertBadRequest(JsonString.class, "true");
        assertBadRequest(JsonNumber.class, "{\"firstName\":\"Tom\"}");
    }

    @Test
    public void testReadMismatchedStructureType() throws Exception {
        assertBadRequest(JsonStructure.class, "\"Tom\"");
        assertBadRequest(JsonObject.class, "42");
    }

    @Test
    public void testReadStructureIsNotCheckedAgainstTheRequestedType() throws Exception {
        // the MicroProfile Rest Client reads a JSON array for a Collection<JsonObject>
        assertThat(readFrom(JsonObject.class, null, new ByteArrayInputStream("[{\"a\":1}]".getBytes())),
            equalTo(Json.createArrayBuilder().add(Json.createObjectBuilder().add("a", 1)).build()));
    }

    @Test
    public void testReadEmptyBody() throws Exception {
        assertBadRequest(JsonValue.class, "");
        assertBadRequest(JsonString.class, "");
        assertBadRequest(JsonNumber.class, "");
        assertBadRequest(JsonStructure.class, "");
        assertBadRequest(JsonObject.class, "");
    }

    @Test
    public void testWriteJsonString() throws Exception {
        assertThat(write(Json.createValue("Tom"), JsonString.class), equalTo("\"Tom\""));
    }

    @Test
    public void testWriteJsonNumber() throws Exception {
        assertThat(write(Json.createValue(42), JsonNumber.class), equalTo("42"));
        assertThat(write(Json.createValue(1.5d), JsonNumber.class), equalTo("1.5"));
    }

    @Test
    public void testWriteJsonLiterals() throws Exception {
        assertThat(write(JsonValue.TRUE, JsonValue.class), equalTo("true"));
        assertThat(write(JsonValue.FALSE, JsonValue.class), equalTo("false"));
        assertThat(write(JsonValue.NULL, JsonValue.class), equalTo("null"));
    }

    @Test
    public void testWriteJsonObjectAsJsonValue() throws Exception {
        final JsonObject obj = Json.createObjectBuilder()
            .add("firstName", "Tom")
            .build();

        assertThat(write(obj, JsonValue.class), equalTo("{\"firstName\":\"Tom\"}"));
    }

    @Test
    public void testWriteJsonArrayAsJsonValue() throws Exception {
        final JsonArray arr = Json.createArrayBuilder()
            .add("Tom")
            .add(1)
            .build();

        assertThat(write(arr, JsonValue.class), equalTo("[\"Tom\",1]"));
    }

    @Test
    public void testReadDetectsEncodingWithoutCharset() throws Exception {
        final String json = "{\"a\":\"T\u00f6m\"}";
        final JsonObject expected = Json.createObjectBuilder().add("a", "T\u00f6m").build();
        for (Charset charset : new Charset[] {StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE,
            Charset.forName("UTF-32LE"), Charset.forName("UTF-32BE")}) {
            assertThat(charset.name(), readFrom(JsonObject.class, MediaType.APPLICATION_JSON_TYPE,
                new ByteArrayInputStream(json.getBytes(charset))), equalTo(expected));
        }
        // byte order marks
        assertThat(readFrom(JsonObject.class, null, new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_16))),
            equalTo(expected));
        assertThat(readFrom(JsonObject.class, null, withPrefix(new byte[] {(byte)0xFF, (byte)0xFE}, json,
            StandardCharsets.UTF_16LE)), equalTo(expected));
    }

    @Test
    public void testWriteWithCharset() throws Exception {
        final MediaType mediaType = MediaType.APPLICATION_JSON_TYPE.withCharset(StandardCharsets.ISO_8859_1.name());
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        provider.writeTo(Json.createValue("T\u00f6m"), JsonString.class, null, null, mediaType, null, out);
        assertArrayEquals("\"T\u00f6m\"".getBytes(StandardCharsets.ISO_8859_1), out.toByteArray());
    }

    @Test
    public void testWriteAndReadRoundTripWithCharset() throws Exception {
        final JsonObject obj = Json.createObjectBuilder().add("n", "T\u00f6m").build();
        for (String charset : new String[] {"ISO-8859-1", "UTF-16", "UTF-16LE", "UTF-8"}) {
            final MediaType mediaType = MediaType.APPLICATION_JSON_TYPE.withCharset(charset);
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            provider.writeTo(obj, JsonObject.class, null, null, mediaType, null, out);
            assertThat(charset, readFrom(JsonObject.class, mediaType, new ByteArrayInputStream(out.toByteArray())),
                equalTo(obj));
        }
    }

    @Test
    public void testReadAndWriteWithQuotedCharset() throws Exception {
        final MediaType mediaType = MediaType.valueOf("application/json;charset=\"ISO-8859-1\"");
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        provider.writeTo(Json.createValue("T\u00f6m"), JsonString.class, null, null, mediaType,
            new MetadataMap<>(), out);
        assertArrayEquals("\"T\u00f6m\"".getBytes(StandardCharsets.ISO_8859_1), out.toByteArray());
        assertThat(readFrom(JsonString.class, mediaType, new ByteArrayInputStream(out.toByteArray())),
            equalTo(Json.createValue("T\u00f6m")));
    }

    @Test
    public void testReadAndWriteWithUnsupportedCharset() throws Exception {
        for (String charset : new String[] {"unknown", "not a charset"}) {
            final MediaType mediaType = MediaType.valueOf("application/json;charset=\"" + charset + "\"");
            final MultivaluedMap<String, Object> headers = new MetadataMap<>();
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            provider.writeTo(Json.createValue("T\u00f6m"), JsonString.class, null, null, mediaType, headers, out);
            assertArrayEquals(charset, "\"T\u00f6m\"".getBytes(StandardCharsets.UTF_8), out.toByteArray());
            assertThat(charset, readFrom(JsonString.class, mediaType, new ByteArrayInputStream(out.toByteArray())),
                equalTo(Json.createValue("T\u00f6m")));
            assertThat(charset, readFrom(JsonNumber.class, mediaType,
                new ByteArrayInputStream("7".getBytes(StandardCharsets.UTF_8))), equalTo(Json.createValue(7)));
        }
    }

    @Test
    public void testDefaultProvidersSelectJsonp() throws Exception {
        final ProviderFactory factory = ServerProviderFactory.createInstance(new ExtensionManagerBus());
        for (MediaType mediaType : new MediaType[] {MediaType.APPLICATION_JSON_TYPE,
            MediaType.valueOf("text/json"), MediaType.valueOf("application/vnd.example+json")}) {
            for (Class<?> type : new Class<?>[] {JsonValue.class, JsonString.class, JsonNumber.class,
                JsonStructure.class, JsonObject.class, JsonArray.class, JsonValue.NULL.getClass(),
                Json.createValue("Tom").getClass(), Json.createValue(42).getClass()}) {
                final String reason = type.getName() + " " + mediaType;
                assertThat(reason, factory.createMessageBodyReader(type, type, null, mediaType,
                    new MessageImpl()), instanceOf(JsrJsonpProvider.class));
                assertThat(reason, factory.createMessageBodyWriter(type, type, null, mediaType,
                    new MessageImpl()), instanceOf(JsrJsonpProvider.class));
            }
            // JSON-B still takes precedence for all other types
            assertThat(factory.createMessageBodyReader(Person.class, Person.class, null, mediaType,
                new MessageImpl()), instanceOf(JsrJsonbProvider.class));
            assertThat(factory.createMessageBodyWriter(Person.class, Person.class, null, mediaType,
                new MessageImpl()), instanceOf(JsrJsonbProvider.class));
        }
    }

    private InputStream withPrefix(byte[] prefix, String json, Charset charset) {
        final byte[] body = json.getBytes(charset);
        final byte[] bytes = new byte[prefix.length + body.length];
        System.arraycopy(prefix, 0, bytes, 0, prefix.length);
        System.arraycopy(body, 0, bytes, prefix.length, body.length);
        return new ByteArrayInputStream(bytes);
    }

    private <T extends JsonValue> T read(Class<T> type, String json) throws IOException {
        return type.cast(readFrom(type, new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
    }

    private JsonValue readFrom(Class<?> type, InputStream in) throws IOException {
        return readFrom(type, null, in);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private JsonValue readFrom(Class<?> type, MediaType mediaType, InputStream in) throws IOException {
        final MessageBodyReader reader = provider;
        return (JsonValue)reader.readFrom(type, null, null, mediaType, null, in);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private String write(JsonValue value, Class<?> type) throws IOException {
        final MessageBodyWriter writer = provider;
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        writer.writeTo(value, type, null, null, null, null, out);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private void assertBadRequest(Class<? extends JsonValue> type, String json) throws IOException {
        try {
            read(type, json);
            fail("400 BAD REQUEST is expected for " + type.getSimpleName() + " and '" + json + "'");
        } catch (WebApplicationException ex) {
            assertThat(ex.getResponse().getStatus(),
                equalTo(Response.Status.BAD_REQUEST.getStatusCode()));
        }
    }

    public static class Person {
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }
}
