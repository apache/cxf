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

package org.apache.cxf.rs.security.saml;

import java.util.logging.Level;
import java.util.logging.Logger;

import org.apache.cxf.common.logging.LogUtils;
import org.apache.cxf.common.util.PropertyUtils;
import org.apache.cxf.endpoint.Endpoint;
import org.apache.cxf.message.Message;
import org.apache.cxf.rt.security.utils.SecurityUtils;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.wss4j.common.cache.MemoryReplayCache;
import org.apache.wss4j.common.cache.ReplayCache;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.common.saml.SamlAssertionWrapper;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.validate.SamlAssertionValidator;
import org.apache.wss4j.dom.validate.Validator;

/**
 * Enforces the "OneTimeUse" Condition of SAML 2.0 assertions received by JAX-RS endpoints. The ID of an
 * assertion with this Condition is cached, and an assertion whose ID is already cached is rejected.
 * Assertions without this Condition are not affected.
 */
public final class SamlOneTimeUseValidator extends SamlAssertionValidator {

    /**
     * Whether to enforce the "OneTimeUse" Condition. The default is "true". The equivalent property for
     * SOAP endpoints, "ws-security.enable.saml.cache", is also supported.
     */
    public static final String ENABLE_SAML_ONE_TIME_USE_CACHE = "security.enable.saml.cache";

    /**
     * The WSS4J ReplayCache instance used to cache the IDs of assertions with a "OneTimeUse" Condition. By
     * default each endpoint has its own in-memory cache, which rejects an assertion that is valid for longer
     * than it can hold the ID (60 minutes). A shared cache must be set to detect a replay across the nodes
     * of a cluster. The equivalent property for SOAP endpoints, "ws-security.saml.cache.instance", is also
     * supported.
     */
    public static final String SAML_ONE_TIME_USE_CACHE_INSTANCE = "security.saml.cache.instance";

    private static final Logger LOG = LogUtils.getL7dLogger(SamlOneTimeUseValidator.class);

    // This is the key used for SOAP endpoints, so that the cache is also closed with the endpoint if the
    // WS-Security module is available
    private static final String ENDPOINT_CACHE_KEY = "ws-" + SAML_ONE_TIME_USE_CACHE_INSTANCE;

    private SamlOneTimeUseValidator() {
        // complete
    }

    /**
     * Check the "OneTimeUse" Condition of an assertion, and cache its ID. This must only be called once all
     * other checks on the assertion have passed, as otherwise a rejected request could use up the ID of a
     * genuine assertion.
     * @param message the current message
     * @param assertion the validated assertion
     * @param data the RequestData that the assertion was validated with
     * @param validator the Validator that validated the assertion
     * @throws WSSecurityException if the assertion has already been used
     */
    public static void validateOneTimeUse(Message message, SamlAssertionWrapper assertion, RequestData data,
                                          Validator validator) throws WSSecurityException {
        if (assertion.getSaml2() == null || assertion.getSaml2().getConditions() == null
            || assertion.getSaml2().getConditions().getOneTimeUse() == null) {
            return;
        }
        if (data.getSamlOneTimeUseReplayCache() != null) {
            // A custom Validator has set a cache, and so has already checked the Condition
            return;
        }
        Object enabled = SecurityUtils.getSecurityPropertyValue(ENABLE_SAML_ONE_TIME_USE_CACHE, message);
        if (enabled != null && !PropertyUtils.isTrue(enabled)) {
            return;
        }

        SamlOneTimeUseValidator oneTimeUseValidator = new SamlOneTimeUseValidator();
        if (validator instanceof SamlAssertionValidator) {
            SamlAssertionValidator samlValidator = (SamlAssertionValidator)validator;
            oneTimeUseValidator.setTtl(samlValidator.getTtl());
            oneTimeUseValidator.setAllowOneTimeUseBeyondCacheTTL(
                samlValidator.isAllowOneTimeUseBeyondCacheTTL());
        }
        data.setSamlOneTimeUseReplayCache(getReplayCache(message));
        oneTimeUseValidator.checkOneTimeUse(assertion, data);
    }

    private static ReplayCache getReplayCache(Message message) throws WSSecurityException {
        ReplayCache replayCache =
            (ReplayCache)SecurityUtils.getSecurityPropertyValue(SAML_ONE_TIME_USE_CACHE_INSTANCE, message);
        if (replayCache != null) {
            return replayCache;
        }

        Endpoint endpoint = message.getExchange().getEndpoint();
        EndpointInfo info = endpoint != null ? endpoint.getEndpointInfo() : null;
        if (info == null) {
            // Do not silently ignore the Condition
            LOG.log(Level.WARNING, "No replay cache is available to enforce a SAML OneTimeUse Condition");
            throw new WSSecurityException(WSSecurityException.ErrorCode.FAILURE, "invalidSAMLsecurity");
        }
        synchronized (info) {
            replayCache = (ReplayCache)info.getProperty(ENDPOINT_CACHE_KEY);
            if (replayCache == null) {
                replayCache = new MemoryReplayCache();
                info.setProperty(ENDPOINT_CACHE_KEY, replayCache);
            }
            return replayCache;
        }
    }
}
