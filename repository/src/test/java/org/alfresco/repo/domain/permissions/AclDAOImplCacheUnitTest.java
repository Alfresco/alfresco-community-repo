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
package org.alfresco.repo.domain.permissions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;

import org.alfresco.repo.cache.MemoryCache;
import org.alfresco.repo.cache.SimpleCache;
import org.alfresco.repo.domain.qname.QNameDAO;
import org.alfresco.repo.security.permissions.ACEType;
import org.alfresco.repo.security.permissions.AccessControlEntry;
import org.alfresco.repo.security.permissions.AccessControlList;
import org.alfresco.service.cmr.security.AccessStatus;
import org.alfresco.service.cmr.security.PermissionService;
import org.alfresco.service.namespace.QName;
import org.alfresco.util.Pair;

/** Mock-based unit tests for {@link AclDAOImpl#cacheAccessControlLists(List)}. */
public class AclDAOImplCacheUnitTest
{
    private static final QName PERMISSION_TYPE = QName.createQName("{http://www.alfresco.org/model/content/1.0}cmobject");

    private AclDAOImpl aclDAO;
    private AclCrudDAO aclCrudDAO;
    private SimpleCache<Serializable, AccessControlList> aclCache;

    @Before
    public void setUp()
    {
        aclCrudDAO = mock(AclCrudDAO.class);
        QNameDAO qnameDAO = mock(QNameDAO.class);
        Permission permission = mock(Permission.class);
        when(permission.getTypeQNameId()).thenReturn(7L);
        when(permission.getName()).thenReturn(PermissionService.READ);
        when(aclCrudDAO.getPermission(anyLong())).thenReturn(permission);
        when(qnameDAO.getQName(7L)).thenReturn(new Pair<>(7L, PERMISSION_TYPE));
        aclCache = new MemoryCache<>();

        aclDAO = new AclDAOImpl();
        aclDAO.setAclCrudDAO(aclCrudDAO);
        aclDAO.setQnameDAO(qnameDAO);
        aclDAO.setAclCache(aclCache);
    }

    @Test
    public void missingAclsAreLoadedInOneBatchAndCached()
    {
        AclEntity cached = acl(1L);
        AclEntity withAces = acl(2L);
        AclEntity withoutAces = acl(3L);
        aclCache.put(cached, mock(AccessControlList.class));
        List<Long> ids = Arrays.asList(1L, 2L, 3L);
        when(aclCrudDAO.getAcls(ids)).thenReturn(Arrays.asList(cached, withAces, withoutAces));
        Map<Long, List<Map<String, Object>>> rows = new HashMap<>();
        rows.put(2L, Arrays.asList(aceRow(2L, "GROUP_EVERYONE")));
        when(aclCrudDAO.getAcesAndAuthoritiesByAcls(Arrays.asList(2L, 3L))).thenReturn(rows);

        aclDAO.cacheAccessControlLists(ids);

        AccessControlList acl2 = aclCache.get(withAces);
        assertNotNull(acl2);
        assertEquals(1, acl2.getEntries().size());
        AccessControlEntry ace = acl2.getEntries().get(0);
        assertEquals("GROUP_EVERYONE", ace.getAuthority());
        assertEquals(AccessStatus.ALLOWED, ace.getAccessStatus());
        assertEquals(PermissionService.READ, ace.getPermission().getName());
        AccessControlList acl3 = aclCache.get(withoutAces);
        assertNotNull(acl3);
        assertTrue(acl3.getEntries().isEmpty());
        // the cached ACL is not loaded again, and the cached ACLs are used by getAccessControlList
        verify(aclCrudDAO, never()).getAcesAndAuthoritiesByAcl(anyLong());
    }

    @Test
    public void allCachedMeansNoAceQuery()
    {
        AclEntity cached = acl(1L);
        aclCache.put(cached, mock(AccessControlList.class));
        when(aclCrudDAO.getAcls(Arrays.asList(1L))).thenReturn(Arrays.asList(cached));

        aclDAO.cacheAccessControlLists(Arrays.asList(1L));

        verify(aclCrudDAO, never()).getAcesAndAuthoritiesByAcls(anyList());
    }

    @Test
    public void noIdsMeansNoQuery()
    {
        aclDAO.cacheAccessControlLists(Collections.emptyList());
        verify(aclCrudDAO, never()).getAcls(anyList());
    }

    private AclEntity acl(Long id)
    {
        AclEntity acl = new AclEntity();
        acl.setId(id);
        acl.setVersion(0L);
        acl.setAclId("acl-" + id);
        return acl;
    }

    private Map<String, Object> aceRow(Long aclId, String authority)
    {
        Map<String, Object> row = new HashMap<>();
        row.put("aclId", aclId);
        row.put("allowed", Boolean.TRUE);
        row.put("applies", ACEType.ALL.getId());
        row.put("authority", authority);
        row.put("permissionId", 5L);
        row.put("pos", 0);
        return row;
    }
}
