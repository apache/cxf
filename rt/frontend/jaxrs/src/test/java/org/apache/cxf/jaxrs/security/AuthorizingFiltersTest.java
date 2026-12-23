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
package org.apache.cxf.jaxrs.security;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import org.apache.cxf.interceptor.security.AbstractAuthorizingInInterceptor;
import org.apache.cxf.interceptor.security.AccessDeniedException;
import org.apache.cxf.rt.security.claims.interceptor.ClaimsAuthorizingInterceptor;

import org.junit.Test;

import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

public class AuthorizingFiltersTest {
    private final AbstractAuthorizingInInterceptor rolesInterceptor =
        mock(AbstractAuthorizingInInterceptor.class);
    private final ClaimsAuthorizingInterceptor claimsInterceptor = mock(ClaimsAuthorizingInterceptor.class);
    private final ContainerRequestContext context = mock(ContainerRequestContext.class);

    @Test
    public void testSimpleAuthorizingFilterAllowed() throws Exception {
        createRolesFilter().filter(context);
        verify(rolesInterceptor).handleMessage(any());
        verify(context, never()).abortWith(any());
    }

    @Test
    public void testSimpleAuthorizingFilterDenied() throws Exception {
        doThrow(new AccessDeniedException("Unauthorized")).when(rolesInterceptor).handleMessage(any());
        createRolesFilter().filter(context);
        verify(context).abortWith(argThat(response -> response.getStatus() == 403));
    }

    @Test
    public void testSimpleAuthorizingFilterDoesNotHideOtherExceptions() {
        doThrow(new IllegalStateException()).when(rolesInterceptor).handleMessage(any());
        assertThrows(IllegalStateException.class, () -> createRolesFilter().filter(context));
    }

    @Test
    public void testClaimsAuthorizingFilterAllowed() throws Exception {
        new ClaimsAuthorizingFilter(claimsInterceptor).filter(context);
        verify(claimsInterceptor).handleMessage(any());
        verify(context, never()).abortWith(any());
    }

    @Test
    public void testClaimsAuthorizingFilterDenied() throws Exception {
        doThrow(new AccessDeniedException("Unauthorized")).when(claimsInterceptor).handleMessage(any());
        new ClaimsAuthorizingFilter(claimsInterceptor).filter(context);
        verify(context).abortWith(argThat(response -> response.getStatus() == 403));
    }

    private ContainerRequestFilter createRolesFilter() {
        SimpleAuthorizingFilter filter = new SimpleAuthorizingFilter();
        filter.setInterceptor(rolesInterceptor);
        return filter;
    }
}
