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

package org.apache.cxf.systest.http2.netty;

import java.io.IOException;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import org.apache.cxf.jaxrs.ext.StreamingResponse;
import org.apache.cxf.jaxrs.ext.TRACE;

@Path("/web/bookstore")
public class BookStore {
    @GET
    @Path("/booknames")
    @Produces("text/plain")
    public byte[] getBookNames() {
        return "CXF in Action".getBytes();
    }

    @GET
    @Path("/book names")
    @Produces("text/plain")
    public byte[] getBookNamesEncoded() {
        return "CXF in Action".getBytes();
    }

    @GET
    @Path("/bookstream")
    @Produces("application/xml")
    public StreamingResponse<Book> getBookStream() {
        return new StreamingResponse<Book>() {
            public void writeTo(final StreamingResponse.Writer<Book> out) throws IOException {
                // The Netty server does not support asynchronous responses: the response is sent
                // once this method returns, so every book has to be written before then.
                for (int i = 1; i <= 5; i++) {
                    out.write(new Book("Book" + i, i));
                }
            }
        };
    }
    
    @GET
    @Path("/search")
    @Produces("text/plain")
    public String search(@QueryParam("name") String name, @QueryParam("id") String id) {
        return name + "/" + id;
    }

    @POST
    @Path("/echo")
    @Consumes("text/plain")
    @Produces("text/plain")
    public String echo(String bookName) {
        return bookName;
    }

    @TRACE
    @Produces("application/xml")
    @Consumes("application/xml")
    @Path("/trace")
    public Response traceBook() {
        return Response.status(Status.NOT_ACCEPTABLE).build();
    }
}


