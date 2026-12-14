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
package org.alfresco.repo.domain.permissions.ibatis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.mybatis.spring.SqlSessionTemplate;

import org.alfresco.repo.domain.permissions.Acl;
import org.alfresco.repo.domain.permissions.AclEntity;

/** Mock-based unit tests for the batch reads of {@link AclCrudDAOImpl}: more ids than the batch size (500) are read in several queries. */
public class AclCrudDAOImplBatchUnitTest
{
    private static final String SELECT_ACLS = "alfresco.permissions.select_AclsByIds";
    private static final String SELECT_ACES = "alfresco.permissions.select_AcesAndAuthoritiesByAclIds";
    private static final int COUNT = 501;

    private AclCrudDAOImpl aclCrudDAO;
    private SqlSessionTemplate template;
    private List<Long> ids;

    @Before
    public void setUp()
    {
        template = mock(SqlSessionTemplate.class);
        aclCrudDAO = new AclCrudDAOImpl();
        aclCrudDAO.setSqlSessionTemplate(template);
        ids = new ArrayList<>(COUNT);
        for (long id = 1; id <= COUNT; id++)
        {
            ids.add(id);
        }
    }

    @Test
    public void aclsAreReadInBatches()
    {
        when(template.selectList(eq(SELECT_ACLS), any())).thenAnswer(invocation -> {
            List<AclEntity> acls = new ArrayList<>();
            for (Object id : (List<?>) invocation.getArgument(1))
            {
                AclEntity acl = new AclEntity();
                acl.setId((Long) id);
                acl.setVersion(0L);
                acls.add(acl);
            }
            return acls;
        });

        List<Acl> acls = aclCrudDAO.getAcls(ids);

        assertEquals(COUNT, acls.size());
        verify(template).selectList(eq(SELECT_ACLS), argThat((Object batch) -> ((List<?>) batch).size() == 500));
        verify(template).selectList(eq(SELECT_ACLS), argThat((Object batch) -> ((List<?>) batch).size() == 1));
    }

    @Test
    public void acesAreReadInBatchesAndGroupedByAcl()
    {
        when(template.selectList(eq(SELECT_ACES), any())).thenAnswer(invocation -> {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Object id : (List<?>) invocation.getArgument(1))
            {
                // two ACEs for the even ACLs, none for the odd ones
                if (((Long) id) % 2 == 0)
                {
                    rows.add(row((Long) id, "a"));
                    rows.add(row((Long) id, "b"));
                }
            }
            return rows;
        });

        Map<Long, List<Map<String, Object>>> result = aclCrudDAO.getAcesAndAuthoritiesByAcls(ids);

        verify(template, times(2)).selectList(eq(SELECT_ACES), any());
        assertEquals(COUNT / 2, result.size());
        assertEquals(2, result.get(500L).size());
        assertEquals("b", result.get(500L).get(1).get("authority"));
        assertFalse(result.containsKey(501L));
    }

    @Test
    public void noIdsMeansNoQuery()
    {
        assertTrue(aclCrudDAO.getAcls(Collections.emptyList()).isEmpty());
        assertTrue(aclCrudDAO.getAcesAndAuthoritiesByAcls(Collections.emptyList()).isEmpty());
        verify(template, never()).selectList(eq(SELECT_ACLS), anyList());
        verify(template, never()).selectList(eq(SELECT_ACES), anyList());
    }

    private Map<String, Object> row(Long aclId, String authority)
    {
        Map<String, Object> row = new HashMap<>();
        row.put("aclId", aclId);
        row.put("authority", authority);
        return row;
    }
}
