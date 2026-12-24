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
package org.alfresco.repo.event2;

import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;

import org.alfresco.model.ContentModel;
import org.alfresco.repo.event2.filter.ChildAssociationTypeFilter;
import org.alfresco.repo.event2.filter.EventUserFilter;
import org.alfresco.repo.event2.filter.NodeTypeFilter;

/**
 * The users filter is empty by default, so {@link LegacyFilterRepoEventIT} cannot cover it: it is checked here.
 */
public class LegacyFilterMatcherUnitTest
{
    private static final String EXCLUDED_USER = "System";

    private LegacyFilterMatcher matcher;

    @Before
    public void setUp()
    {
        final EventUserFilter userFilter = mock(EventUserFilter.class);
        when(userFilter.isExcluded(EXCLUDED_USER)).thenReturn(true);

        matcher = new LegacyFilterMatcher(mock(NodeTypeFilter.class), mock(ChildAssociationTypeFilter.class), userFilter);
    }

    @Test
    public void shouldMatchNodeChangedByFilteredUser()
    {
        assertTrue(matcher.matchesNode(ContentModel.TYPE_CONTENT, EXCLUDED_USER));
    }

    @Test
    public void shouldMatchChildAssociationChangedByFilteredUser()
    {
        assertTrue(matcher.matchesChildAssociation(ContentModel.ASSOC_CONTAINS, EXCLUDED_USER));
    }
}
