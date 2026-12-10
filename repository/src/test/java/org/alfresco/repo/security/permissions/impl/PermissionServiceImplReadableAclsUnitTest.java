/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2026 Alfresco Software Limited
 * %%
 * This file is part of the Alfresco software.
 * If the software was purchased under a paid Alfresco license, the terms of
 * the paid license agreement will prevail.  Otherwise, the software is
 * provided under the following open source license terms:
 *
 * Alfresco is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Alfresco is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Alfresco. If not, see <http://www.gnu.org/licenses/>.
 * #L%
 */
package org.alfresco.repo.security.permissions.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import org.alfresco.repo.domain.permissions.AclDAO;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.security.permissions.DynamicAuthority;
import org.alfresco.repo.security.permissions.dynamic.ServiceAccountAuthority;
import org.alfresco.service.cmr.security.AccessStatus;
import org.alfresco.service.cmr.security.PermissionService;

/** Mock-based unit tests for {@link PermissionServiceImpl#isReadDecidedByAcl()} and {@link PermissionServiceImpl#getReadableAcls(List)}. */
public class PermissionServiceImplReadableAclsUnitTest
{
    private static final String USER = "alice";

    private PermissionServiceImpl permissionService;
    private AclDAO aclDAO;

    @BeforeClass
    public static void initAuthenticationUtil() throws Exception
    {
        AuthenticationUtil authenticationUtil = new AuthenticationUtil();
        authenticationUtil.setDefaultAdminUserName("admin");
        authenticationUtil.setDefaultGuestUserName("guest");
        authenticationUtil.afterPropertiesSet();
    }

    @Before
    public void setUp()
    {
        aclDAO = mock(AclDAO.class);
        PermissionServiceImpl impl = new PermissionServiceImpl();
        impl.setAclDAO(aclDAO);
        permissionService = spy(impl);
        AuthenticationUtil.setFullyAuthenticatedUser(USER);
    }

    @After
    public void tearDown()
    {
        AuthenticationUtil.clearCurrentSecurityContext();
    }

    @Test
    public void noUserIsNotDecidedByAcl()
    {
        AuthenticationUtil.clearCurrentSecurityContext();
        permissionService.setDynamicAuthorities(Collections.emptyList());
        assertFalse(permissionService.isReadDecidedByAcl());
    }

    @Test
    public void noDynamicAuthorityIsDecidedByAcl()
    {
        permissionService.setDynamicAuthorities(Collections.emptyList());
        assertTrue(permissionService.isReadDecidedByAcl());
    }

    @Test
    public void ownerAdminAndLockOwnerAuthoritiesAreIgnored()
    {
        permissionService.setDynamicAuthorities(Arrays.asList(
                dynamicAuthority(PermissionService.OWNER_AUTHORITY),
                dynamicAuthority(PermissionService.ADMINISTRATOR_AUTHORITY),
                dynamicAuthority(PermissionService.LOCK_OWNER_AUTHORITY)));
        assertTrue(permissionService.isReadDecidedByAcl());
    }

    @Test
    public void otherReadGrantingAuthorityIsNotDecidedByAcl()
    {
        permissionService.setDynamicAuthorities(Arrays.asList(dynamicAuthority("ROLE_CUSTOM")));
        assertFalse(permissionService.isReadDecidedByAcl());
    }

    @Test
    public void serviceAccountAuthorityOfAnotherUserIsDecidedByAcl()
    {
        permissionService.setDynamicAuthorities(Arrays.asList(serviceAccountAuthority(false)));
        assertTrue(permissionService.isReadDecidedByAcl());
    }

    @Test
    public void serviceAccountUserIsNotDecidedByAcl()
    {
        permissionService.setDynamicAuthorities(Arrays.asList(serviceAccountAuthority(true)));
        assertFalse(permissionService.isReadDecidedByAcl());
    }

    @Test
    public void readableAclsAreTheAllowedOnes()
    {
        doReturn(AccessStatus.ALLOWED).when(permissionService).canRead(1L);
        doReturn(AccessStatus.DENIED).when(permissionService).canRead(2L);
        doReturn(AccessStatus.ALLOWED).when(permissionService).canRead(3L);
        List<Long> aclIds = Arrays.asList(1L, 2L, 3L);

        assertEquals(new HashSet<>(Arrays.asList(1L, 3L)), permissionService.getReadableAcls(aclIds));
        verify(aclDAO).cacheAccessControlLists(aclIds);
    }

    @Test
    public void noAclGivesNoReadableAcl()
    {
        assertTrue(permissionService.getReadableAcls(Collections.emptyList()).isEmpty());
        verify(aclDAO, never()).cacheAccessControlLists(anyList());
    }

    @Test
    public void allowPermissionServiceReadsEverything()
    {
        AllowPermissionServiceImpl allow = new AllowPermissionServiceImpl();
        allow.setAclDAO(aclDAO);
        assertEquals(new HashSet<>(Arrays.asList(1L, 2L)), allow.getReadableAcls(Arrays.asList(1L, 2L)));
    }

    private DynamicAuthority dynamicAuthority(String authority)
    {
        DynamicAuthority dynamicAuthority = mock(DynamicAuthority.class);
        when(dynamicAuthority.getAuthority()).thenReturn(authority);
        when(dynamicAuthority.requiredFor()).thenReturn(null);
        when(dynamicAuthority.hasAuthority(any(), any())).thenReturn(true);
        return dynamicAuthority;
    }

    private ServiceAccountAuthority serviceAccountAuthority(boolean userIsServiceAccount)
    {
        ServiceAccountAuthority dynamicAuthority = mock(ServiceAccountAuthority.class);
        when(dynamicAuthority.getAuthority()).thenReturn("ROLE_ADMIN_SERVICE_ACCOUNT");
        when(dynamicAuthority.requiredFor()).thenReturn(null);
        when(dynamicAuthority.hasAuthority(null, USER)).thenReturn(userIsServiceAccount);
        return dynamicAuthority;
    }
}
