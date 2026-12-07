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

import org.junit.Before;
import org.junit.Test;

import org.alfresco.model.ContentModel;
import org.alfresco.query.CannedQuery;
import org.alfresco.query.PagingRequest;
import org.alfresco.repo.tenant.TenantService;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.namespace.QName;
import org.alfresco.util.Pair;

/**
 * Checks that {@link GetChildrenCannedQueryFactory} always picks the permission-checking query (ACS-13428), never the database-sorted one.
 */
public class GetChildrenCannedQueryFactoryUnitTest
{
    private static final NodeRef PARENT = new NodeRef("workspace://SpacesStore/parent");

    private GetChildrenCannedQueryFactory factory;

    @Before
    public void setUp()
    {
        TenantService tenantService = mock(TenantService.class);
        when(tenantService.getName(any(NodeRef.class))).thenAnswer(invocation -> invocation.getArgument(0));

        factory = new GetChildrenCannedQueryFactory();
        factory.setTenantService(tenantService);
    }

    @Test
    public void defaultSortingUsesPermissionCheckingQuery()
    {
        List<Pair<QName, Boolean>> defaultSort = List.of(new Pair<>(SORT_QNAME_NODE_IS_FOLDER, false), new Pair<>(ContentModel.PROP_NAME, true));

        assertSame(GetChildrenCannedQuery.class, query(defaultSort).getClass());
    }

    @Test
    public void otherSortingUsesPermissionCheckingQuery()
    {
        List<Pair<QName, Boolean>> otherSort = List.of(new Pair<>(ContentModel.PROP_MODIFIED, false));

        assertSame(GetChildrenCannedQuery.class, query(otherSort).getClass());
    }

    private CannedQuery<NodeRef> query(List<Pair<QName, Boolean>> sortProps)
    {
        return factory.getCannedQuery(PARENT, null, null, null, null, null, sortProps, new PagingRequest(0, 100));
    }
}
