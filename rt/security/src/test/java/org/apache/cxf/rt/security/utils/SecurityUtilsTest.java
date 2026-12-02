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
package org.apache.cxf.rt.security.utils;

import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.rt.security.SecurityConstants;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class SecurityUtilsTest {

    @Test
    public void testNoSubjectCertConstraints() {
        assertTrue(SecurityUtils.getSubjectCertConstraints(new MessageImpl()).isEmpty());

        Message message = new MessageImpl();
        message.put(SecurityConstants.SUBJECT_CERT_CONSTRAINTS, "");
        assertTrue(SecurityUtils.getSubjectCertConstraints(message).isEmpty());
    }

    @Test
    public void testSubjectCertConstraints() {
        Message message = new MessageImpl();
        message.put(SecurityConstants.SUBJECT_CERT_CONSTRAINTS, ".*CN=alice.*, .*CN=bob.*");
        assertEquals(List.of(".*CN=alice.*", ".*CN=bob.*"),
                     patterns(SecurityUtils.getSubjectCertConstraints(message)));
    }

    @Test
    public void testSubjectCertConstraintsLegacyPropertyName() {
        Message message = new MessageImpl();
        message.put("ws-" + SecurityConstants.SUBJECT_CERT_CONSTRAINTS, ".*CN=alice.*");
        assertEquals(List.of(".*CN=alice.*"), patterns(SecurityUtils.getSubjectCertConstraints(message)));
    }

    @Test
    public void testSubjectCertConstraintsCustomSeparator() {
        Message message = new MessageImpl();
        message.put(SecurityConstants.SUBJECT_CERT_CONSTRAINTS, "CN=alice,O=apache;CN=bob,O=apache");
        message.put(SecurityConstants.CERT_CONSTRAINTS_SEPARATOR, ";");
        assertEquals(List.of("CN=alice,O=apache", "CN=bob,O=apache"),
                     patterns(SecurityUtils.getSubjectCertConstraints(message)));
    }

    @Test
    public void testInvalidSubjectCertConstraint() {
        Message message = new MessageImpl();
        message.put(SecurityConstants.SUBJECT_CERT_CONSTRAINTS, "CN=(alice");
        assertThrows(PatternSyntaxException.class, () -> SecurityUtils.getSubjectCertConstraints(message));
    }

    private static List<String> patterns(Collection<Pattern> constraints) {
        return constraints.stream().map(Pattern::pattern).collect(Collectors.toList());
    }
}
