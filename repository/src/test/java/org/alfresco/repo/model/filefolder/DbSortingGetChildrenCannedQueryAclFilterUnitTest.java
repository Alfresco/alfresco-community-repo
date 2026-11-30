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

import static java.util.Collections.emptyList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.alfresco.repo.node.getchildren.GetChildrenCannedQuery.SORT_QNAME_NODE_IS_FOLDER;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import org.alfresco.model.ContentModel;
import org.alfresco.query.CannedQueryPageDetails;
import org.alfresco.query.CannedQueryParameters;
import org.alfresco.query.CannedQuerySortDetails;
import org.alfresco.query.CannedQuerySortDetails.SortOrder;
import org.alfresco.repo.domain.node.NodeDAO;
import org.alfresco.repo.domain.qname.QNameDAO;
import org.alfresco.repo.domain.query.CannedQueryDAO;
import org.alfresco.repo.node.getchildren.FilterSortNodeEntity;
import org.alfresco.repo.node.getchildren.GetChildrenCannedQueryParams;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.security.permissions.impl.PermissionServiceImpl;
import org.alfresco.repo.security.permissions.impl.acegi.MethodSecurityBean;
import org.alfresco.repo.tenant.TenantService;
import org.alfresco.service.cmr.dictionary.DictionaryService;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.NodeService;
import org.alfresco.service.cmr.security.AuthorityService;
import org.alfresco.service.namespace.QName;
import org.alfresco.util.Pair;

/** Mock-based unit tests for the ACL filter of {@link DbSortingGetChildrenCannedQuery}. */
public class DbSortingGetChildrenCannedQueryAclFilterUnitTest
{
    private static final String NAMESPACE = "alfresco.node";
    private static final String QUERY_ACL_IDS = "select_GetChildrenCannedQueryAclIds";
    private static final String QUERY_COUNT = "count_GetChildrenCannedQueryWithPropsSorted";
    private static final String QUERY_SELECT_SORTED = "select_GetChildrenCannedQueryWithPropsSorted";
    private static final String QUERY_SELECT_OLD_PATH = "select_GetChildrenCannedQueryWithProps";
    private static final String USER = "alice";
    private static final Long OWNABLE_ID = 101L;
    private static final Long OWNER_ID = 102L;

    private QNameDAO qnameDAO;
    private CannedQueryDAO cannedQueryDAO;
    private PermissionServiceImpl permissionService;
    private AuthorityService authorityService;
    private FilterSortNodeEntity params;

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
        qnameDAO = mock(QNameDAO.class);
        cannedQueryDAO = mock(CannedQueryDAO.class);
        permissionService = mock(PermissionServiceImpl.class);
        authorityService = mock(AuthorityService.class);
        when(qnameDAO.getQName(ContentModel.ASPECT_OWNABLE)).thenReturn(new Pair<>(OWNABLE_ID, ContentModel.ASPECT_OWNABLE));
        when(qnameDAO.getQName(ContentModel.PROP_OWNER)).thenReturn(new Pair<>(OWNER_ID, ContentModel.PROP_OWNER));
        when(permissionService.isReadDecidedByAcl()).thenReturn(true);
        params = new FilterSortNodeEntity();
        params.setParentNodeId(1L);
        AuthenticationUtil.setFullyAuthenticatedUser(USER);
    }

    @After
    public void tearDown()
    {
        AuthenticationUtil.clearCurrentSecurityContext();
    }

    @Test
    public void noPermissionServiceMeansNoFilter()
    {
        DbSortingGetChildrenCannedQuery query = createQuery(null, 1000);
        execute(query);
        verify(cannedQueryDAO, never()).executeQuery(eq(NAMESPACE), eq(QUERY_ACL_IDS), any(), anyInt(), anyInt());
        assertFastPathWithoutFilter(query);
    }

    @Test
    public void administratorMeansNoFilter()
    {
        when(authorityService.hasAdminAuthority()).thenReturn(true);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        verify(cannedQueryDAO, never()).executeQuery(eq(NAMESPACE), eq(QUERY_ACL_IDS), any(), anyInt(), anyInt());
        assertFastPathWithoutFilter(query);
    }

    @Test
    public void systemUserMeansNoFilter()
    {
        AuthenticationUtil.setRunAsUserSystem();
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        verify(cannedQueryDAO, never()).executeQuery(eq(NAMESPACE), eq(QUERY_ACL_IDS), any(), anyInt(), anyInt());
        assertFastPathWithoutFilter(query);
    }

    @Test
    public void readNotDecidedByAclUsesOldPath()
    {
        when(permissionService.isReadDecidedByAcl()).thenReturn(false);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        verify(cannedQueryDAO, never()).executeQuery(eq(NAMESPACE), eq(QUERY_ACL_IDS), any(), anyInt(), anyInt());
        assertOldPath(query);
    }

    @Test
    public void childWithoutAclUsesOldPath()
    {
        givenAclIds(1L, null);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        verify(permissionService, never()).getReadableAcls(anyList());
        assertOldPath(query);
    }

    @Test
    public void allAclsReadableMeansNoFilter()
    {
        givenAclIds(1L, 2L, 3L);
        givenReadable(1L, 2L, 3L);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        assertFastPathWithoutFilter(query);
    }

    @Test
    public void fewReadableAclsAreIncluded()
    {
        givenAclIds(1L, 2L, 3L, 4L, 5L);
        givenReadable(2L);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        assertEquals(Arrays.asList(2L), params.getAclIncludeIds());
        assertNull(params.getAclExcludeIds());
        assertOwnerFilter();
        assertFastPath(query);
    }

    @Test
    public void fewDeniedAclsAreExcluded()
    {
        givenAclIds(1L, 2L, 3L, 4L, 5L);
        givenReadable(1L, 2L, 4L, 5L);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        assertNull(params.getAclIncludeIds());
        assertEquals(Arrays.asList(3L), params.getAclExcludeIds());
        assertOwnerFilter();
        assertFastPath(query);
    }

    @Test
    public void noReadableAclGivesEmptyIncludeList()
    {
        givenAclIds(1L, 2L);
        givenReadable();
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        assertTrue(params.getAclIncludeIds().isEmpty());
        assertNull(params.getAclExcludeIds());
        assertOwnerFilter();
        assertFastPath(query);
    }

    @Test
    public void filterAboveTheLimitUsesOldPath()
    {
        givenAclIds(1L, 2L, 3L, 4L);
        givenReadable(1L, 2L);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1);
        execute(query);
        assertOldPath(query);
    }

    @Test
    public void filterAtTheLimitIsUsed()
    {
        givenAclIds(1L, 2L, 3L, 4L);
        givenReadable(1L, 2L);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 2);
        execute(query);
        assertEquals(2, params.getAclIncludeIds().size());
        assertFastPath(query);
    }

    @Test
    public void missingOwnerQNamesAreLeftOut()
    {
        when(qnameDAO.getQName(ContentModel.ASPECT_OWNABLE)).thenReturn(null);
        when(qnameDAO.getQName(ContentModel.PROP_OWNER)).thenReturn(null);
        givenAclIds(1L, 2L);
        givenReadable(1L);
        DbSortingGetChildrenCannedQuery query = createQuery(permissionService, 1000);
        execute(query);
        assertEquals(USER, params.getAclOwner());
        assertNull(params.getOwnableAspectQNameId());
        assertNull(params.getOwnerPropQNameId());
        assertFastPath(query);
    }

    private void givenAclIds(Long... aclIds)
    {
        when(cannedQueryDAO.<Long> executeQuery(eq(NAMESPACE), eq(QUERY_ACL_IDS), any(), eq(0), eq(Integer.MAX_VALUE))).thenReturn(Arrays.asList(aclIds));
    }

    private void givenReadable(Long... aclIds)
    {
        Set<Long> readable = new HashSet<>(Arrays.asList(aclIds));
        when(permissionService.getReadableAcls(anyList())).thenReturn(readable);
    }

    @SuppressWarnings("unchecked")
    private DbSortingGetChildrenCannedQuery createQuery(PermissionServiceImpl permissionService, int maxAclFilterSize)
    {
        GetChildrenCannedQueryParams paramBean = new GetChildrenCannedQueryParams(new NodeRef("workspace://SpacesStore/parent"), null, null, null, null, null, null);
        CannedQuerySortDetails sortDetails = new CannedQuerySortDetails(new Pair<Object, SortOrder>(SORT_QNAME_NODE_IS_FOLDER, SortOrder.DESCENDING));
        CannedQueryParameters parameters = new CannedQueryParameters(paramBean, new CannedQueryPageDetails(0, 10), sortDetails);
        return new DbSortingGetChildrenCannedQuery(mock(NodeDAO.class), qnameDAO, cannedQueryDAO, null, mock(TenantService.class), mock(NodeService.class), mock(MethodSecurityBean.class), parameters,
                mock(HiddenAspect.class), mock(DictionaryService.class), null, permissionService, authorityService, maxAclFilterSize);
    }

    private List<NodeRef> execute(DbSortingGetChildrenCannedQuery query)
    {
        List<Pair<QName, SortOrder>> sortPairs = Arrays.asList(new Pair<>(SORT_QNAME_NODE_IS_FOLDER, SortOrder.DESCENDING));
        GetChildrenCannedQueryParams paramBean = (GetChildrenCannedQueryParams) query.getParameters().getParameterBean();
        return query.executeQuery(emptyList(), sortPairs, params, paramBean, 1);
    }

    private void assertOwnerFilter()
    {
        assertEquals(USER, params.getAclOwner());
        assertEquals(OWNABLE_ID, params.getOwnableAspectQNameId());
        assertEquals(OWNER_ID, params.getOwnerPropQNameId());
    }

    private void assertFastPathWithoutFilter(DbSortingGetChildrenCannedQuery query)
    {
        assertNull(params.getAclIncludeIds());
        assertNull(params.getAclExcludeIds());
        assertNull(params.getAclOwner());
        assertFastPath(query);
    }

    private void assertFastPath(DbSortingGetChildrenCannedQuery query)
    {
        verify(cannedQueryDAO).executeCountQuery(NAMESPACE, QUERY_COUNT, params);
        verify(cannedQueryDAO).executeQuery(eq(NAMESPACE), eq(QUERY_SELECT_SORTED), eq(params), eq(0), eq(Integer.MAX_VALUE), any());
        verify(cannedQueryDAO, never()).executeQuery(eq(NAMESPACE), eq(QUERY_SELECT_OLD_PATH), any(), anyInt(), anyInt(), any());
        assertFalse(query.isApplyPostQueryPaging());
        assertTrue(query.isApplyPostQueryPermissions());
    }

    private void assertOldPath(DbSortingGetChildrenCannedQuery query)
    {
        assertNull(params.getAclIncludeIds());
        assertNull(params.getAclExcludeIds());
        verify(cannedQueryDAO, never()).executeCountQuery(any(), any(), any());
        verify(cannedQueryDAO, never()).executeQuery(eq(NAMESPACE), eq(QUERY_SELECT_SORTED), any(), anyInt(), anyInt(), any());
        verify(cannedQueryDAO).executeQuery(eq(NAMESPACE), eq(QUERY_SELECT_OLD_PATH), eq(params), eq(0), eq(Integer.MAX_VALUE), any());
        assertTrue(query.isApplyPostQueryPaging());
        assertTrue(query.isApplyPostQueryPermissions());
    }
}
