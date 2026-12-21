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
package org.alfresco.repo.model.filefolder;

import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.alfresco.repo.node.getchildren.GetChildrenCannedQuery.SORT_QNAME_NODE_IS_FOLDER;

import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import org.alfresco.model.ContentModel;
import org.alfresco.query.CannedQuery;
import org.alfresco.query.PagingRequest;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.tenant.TenantService;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.security.AuthorityService;
import org.alfresco.service.namespace.QName;
import org.alfresco.util.Pair;

/**
 * Checks which query {@link GetChildrenCannedQueryFactory} picks (ACS-13428): the database-sorted query only for users who can read every child.
 */
public class GetChildrenCannedQueryFactoryUnitTest
{
    private static final NodeRef PARENT = new NodeRef("workspace://SpacesStore/parent");
    private static final List<Pair<QName, Boolean>> DEFAULT_SORT = List.of(new Pair<>(SORT_QNAME_NODE_IS_FOLDER, false), new Pair<>(ContentModel.PROP_NAME, true));
    private static final List<Pair<QName, Boolean>> OTHER_SORT = List.of(new Pair<>(ContentModel.PROP_MODIFIED, false));

    private GetChildrenCannedQueryFactory factory;
    private AuthorityService authorityService;

    @Before
    public void setUp() throws Exception
    {
        new AuthenticationUtil().afterPropertiesSet();

        TenantService tenantService = mock(TenantService.class);
        when(tenantService.getName(any(NodeRef.class))).thenAnswer(invocation -> invocation.getArgument(0));
        authorityService = mock(AuthorityService.class);

        factory = new GetChildrenCannedQueryFactory();
        factory.setTenantService(tenantService);
        factory.setAuthorityService(authorityService);
    }

    @After
    public void tearDown()
    {
        AuthenticationUtil.clearCurrentSecurityContext();
    }

    @Test
    public void adminWithDefaultSortingUsesDbSortingQuery()
    {
        AuthenticationUtil.setFullyAuthenticatedUser("admin");
        when(authorityService.hasAdminAuthority()).thenReturn(true);

        assertSame(DbSortingGetChildrenCannedQuery.class, query(DEFAULT_SORT).getClass());
    }

    @Test
    public void systemWithDefaultSortingUsesDbSortingQuery()
    {
        AuthenticationUtil.setRunAsUserSystem();

        assertSame(DbSortingGetChildrenCannedQuery.class, query(DEFAULT_SORT).getClass());
    }

    @Test
    public void normalUserWithDefaultSortingUsesPermissionCheckingQuery()
    {
        AuthenticationUtil.setFullyAuthenticatedUser("user3");
        when(authorityService.hasAdminAuthority()).thenReturn(false);

        assertSame(GetChildrenCannedQuery.class, query(DEFAULT_SORT).getClass());
    }

    @Test
    public void adminWithOtherSortingUsesPermissionCheckingQuery()
    {
        AuthenticationUtil.setFullyAuthenticatedUser("admin");
        when(authorityService.hasAdminAuthority()).thenReturn(true);

        assertSame(GetChildrenCannedQuery.class, query(OTHER_SORT).getClass());
    }

    @Test
    public void withoutAuthorityServiceOnlySystemUsesDbSortingQuery()
    {
        factory.setAuthorityService(null);

        AuthenticationUtil.setFullyAuthenticatedUser("admin");
        assertSame(GetChildrenCannedQuery.class, query(DEFAULT_SORT).getClass());

        AuthenticationUtil.setRunAsUserSystem();
        assertSame(DbSortingGetChildrenCannedQuery.class, query(DEFAULT_SORT).getClass());
    }

    @Test
    public void dbSortingDisabledAlwaysUsesPermissionCheckingQuery()
    {
        factory.setDbSortingEnabled(false);

        AuthenticationUtil.setFullyAuthenticatedUser("admin");
        when(authorityService.hasAdminAuthority()).thenReturn(true);
        assertSame(GetChildrenCannedQuery.class, query(DEFAULT_SORT).getClass());

        AuthenticationUtil.setRunAsUserSystem();
        assertSame(GetChildrenCannedQuery.class, query(DEFAULT_SORT).getClass());
    }

    private CannedQuery<NodeRef> query(List<Pair<QName, Boolean>> sortProps)
    {
        return factory.getCannedQuery(PARENT, null, null, null, null, null, sortProps, new PagingRequest(0, 100));
    }
}
