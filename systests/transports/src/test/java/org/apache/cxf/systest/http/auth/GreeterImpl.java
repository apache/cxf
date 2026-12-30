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
package org.apache.cxf.systest.http.auth;

import java.util.List;
import java.util.Map;

import jakarta.annotation.Resource;
import jakarta.xml.ws.WebServiceContext;
import org.apache.cxf.helpers.CastUtils;
import org.apache.cxf.message.Message;
import org.apache.hello_world.Greeter;
import org.apache.hello_world.messages.PingMeFault;


public class GreeterImpl implements Greeter {
    @Resource
    private WebServiceContext context;

    public String sayHi() {
        final Map<String, List<String>> headers = CastUtils.cast((Map<?, ?>)context
                .getMessageContext()
                .get(Message.PROTOCOL_HEADERS));
        if (headers.get("Proxy-Authorization") != null) {
            return "Hi " + headers.get("Proxy-Authorization");
        } else {
            return "Hi";
        }
    }

    public void pingMe() throws PingMeFault {
    }

    public String greetMe(String requestType) {
        return null;
    }

}
