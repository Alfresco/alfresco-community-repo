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

import java.util.Objects;

import org.alfresco.repo.event2.filter.ChildAssociationTypeFilter;
import org.alfresco.repo.event2.filter.EventUserFilter;
import org.alfresco.repo.event2.filter.NodeTypeFilter;
import org.alfresco.service.namespace.QName;

/**
 * Checks whether an event matches the {@code repo.event2.filter.nodeTypes}, {@code childAssocTypes} or {@code users} settings, i.e. whether ACS 26.x and earlier would have dropped it.
 * <p>
 * The result is sent as the {@link Event2MessageHeaders#LEGACY_FILTER_MATCH} header. The event is only dropped when {@code repo.event2.filter.enabled} is {@code true}.
 * <p>
 * Transition aid for 27.x only; to be removed in 28.1 together with {@code repo.event2.filter.enabled}.
 */
class LegacyFilterMatcher
{
    private final NodeTypeFilter nodeTypeFilter;
    private final ChildAssociationTypeFilter childAssociationTypeFilter;
    private final EventUserFilter userFilter;

    LegacyFilterMatcher(NodeTypeFilter nodeTypeFilter, ChildAssociationTypeFilter childAssociationTypeFilter, EventUserFilter userFilter)
    {
        this.nodeTypeFilter = Objects.requireNonNull(nodeTypeFilter);
        this.childAssociationTypeFilter = Objects.requireNonNull(childAssociationTypeFilter);
        this.userFilter = Objects.requireNonNull(userFilter);
    }

    /**
     * @return {@code true} if the node type matches {@code repo.event2.filter.nodeTypes} or the user matches {@code repo.event2.filter.users}
     */
    boolean matchesNode(QName nodeType, String user)
    {
        return nodeTypeFilter.isExcluded(nodeType) || userFilter.isExcluded(user);
    }

    /**
     * @return {@code true} if the association type matches {@code repo.event2.filter.childAssocTypes} or the user matches {@code repo.event2.filter.users}
     */
    boolean matchesChildAssociation(QName childAssocType, String user)
    {
        return childAssociationTypeFilter.isExcluded(childAssocType) || userFilter.isExcluded(user);
    }
}
