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
package org.apache.cxf.rs.security.xml;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.rt.security.SecurityConstants;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Check that the subject constraints configured on a message only apply to that message.
 */
public class SubjectConstraintsPerMessageTest {

    @Test
    public void testXmlSigInHandler() {
        AbstractXmlSigInHandler handler = new AbstractXmlSigInHandler();
        runChecks(handler::setSubjectConstraints, handler::getSubjectContraints);
    }

    @Test
    public void testXmlSecInInterceptor() {
        XmlSecInInterceptor interceptor = new XmlSecInInterceptor();
        runChecks(interceptor::setSubjectConstraints, interceptor::getSubjectContraints);
    }

    private static void runChecks(Consumer<List<String>> setter,
                                  Function<Message, Collection<Pattern>> getter) {
        setter.accept(Collections.singletonList(".*CN=alice.*"));

        Collection<Pattern> first = getter.apply(createMessage(".*CN=bob.*, .*CN=carol.*"));
        Collection<Pattern> second = getter.apply(createMessage(".*CN=dave.*"));

        // Processing the second message must not alter the constraints in use for the first one
        assertEquals(Arrays.asList(".*CN=bob.*", ".*CN=carol.*"), patterns(first));
        assertEquals(Collections.singletonList(".*CN=dave.*"), patterns(second));

        // The constraints set on the handler still apply if there are none on the message
        assertEquals(Collections.singletonList(".*CN=alice.*"), patterns(getter.apply(new MessageImpl())));

        // A custom separator allows a constraint to contain a comma
        Message message = createMessage("CN=bob,O=apache.org; CN=carol,O=apache.org");
        message.put(SecurityConstants.CERT_CONSTRAINTS_SEPARATOR, ";");
        assertEquals(Arrays.asList("CN=bob,O=apache.org", "CN=carol,O=apache.org"),
                     patterns(getter.apply(message)));

        // An empty value is treated as not configured
        assertEquals(Collections.singletonList(".*CN=alice.*"), patterns(getter.apply(createMessage(""))));
    }

    private static Message createMessage(String constraints) {
        Message message = new MessageImpl();
        message.put(SecurityConstants.SUBJECT_CERT_CONSTRAINTS, constraints);
        return message;
    }

    private static List<String> patterns(Collection<Pattern> constraints) {
        return constraints.stream().map(Pattern::pattern).collect(Collectors.toList());
    }
}
