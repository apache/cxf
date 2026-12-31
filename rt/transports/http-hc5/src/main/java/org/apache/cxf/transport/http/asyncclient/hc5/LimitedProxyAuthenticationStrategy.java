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

package org.apache.cxf.transport.http.asyncclient.hc5;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.apache.hc.client5.http.auth.AuthChallenge;
import org.apache.hc.client5.http.auth.AuthScheme;
import org.apache.hc.client5.http.auth.ChallengeType;
import org.apache.hc.client5.http.impl.DefaultAuthenticationStrategy;
import org.apache.hc.core5.http.protocol.HttpContext;

/**
 * HttpClient before 5.7 starts the proxy authentication again when it gets a 407 response after the proxy accepted
 * the credentials, which never ends if the target server always sends a 407 response. This strategy gives
 * up after a few attempts for a request, so that the response is returned.
 */
class LimitedProxyAuthenticationStrategy extends DefaultAuthenticationStrategy {
    static final int MAX_ATTEMPTS = 3;
    private static final String ATTEMPTS = LimitedProxyAuthenticationStrategy.class.getName() + ".ATTEMPTS";

    @Override
    public List<AuthScheme> select(ChallengeType challengeType, Map<String, AuthChallenge> challenges,
                                   HttpContext context) {
        final Integer previous = (Integer)context.getAttribute(ATTEMPTS);
        final int attempts = previous == null ? 1 : previous + 1;
        if (attempts > MAX_ATTEMPTS) {
            return Collections.emptyList();
        }
        context.setAttribute(ATTEMPTS, attempts);
        return super.select(challengeType, challenges, context);
    }
}
