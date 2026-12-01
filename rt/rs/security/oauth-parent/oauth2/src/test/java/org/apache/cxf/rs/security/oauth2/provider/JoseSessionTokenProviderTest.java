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
package org.apache.cxf.rs.security.oauth2.provider;

import java.util.Collections;

import org.apache.cxf.rs.security.oauth2.common.OAuthRedirectionState;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class JoseSessionTokenProviderTest {

    private final JoseSessionTokenProvider provider = new JoseSessionTokenProvider();

    @Test
    public void testStateRoundTripWithSeparatorCharacters() {
        OAuthRedirectionState state = new OAuthRedirectionState();
        state.setClientId("client");
        state.setClientCodeChallenge("x|evil-scope|https://evil");
        state.setState("a|b.c,d=e{f}[g]%h");
        state.setProposedScope("read");
        state.setRedirectUri("https://client/cb?a=1,2");
        state.setResponseType("code");
        state.setExtraProperties(Collections.singletonMap("k=1", "v|2"));
        state.setClientCodeChallengeMethod("plain");

        OAuthRedirectionState state2 =
            provider.convertStateStringToState(provider.convertStateToString(state));

        assertEquals("client", state2.getClientId());
        assertNull(state2.getAudience());
        assertEquals("x|evil-scope|https://evil", state2.getClientCodeChallenge());
        assertEquals("a|b.c,d=e{f}[g]%h", state2.getState());
        assertEquals("read", state2.getProposedScope());
        assertEquals("https://client/cb?a=1,2", state2.getRedirectUri());
        assertNull(state2.getNonce());
        assertEquals("code", state2.getResponseType());
        assertEquals(Collections.singletonMap("k=1", "v|2"), state2.getExtraProperties());
        assertEquals("plain", state2.getClientCodeChallengeMethod());
    }
}
