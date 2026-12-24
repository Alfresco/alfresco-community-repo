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

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.PeerAssociationResource;
import org.alfresco.repo.event.v1.model.RepoEvent;
import org.alfresco.repo.event.v1.model.Resource;

@SuppressWarnings("deprecation")
public class Event2MessageHeadersUnitTest
{
    private static final String NODE_CREATED = "org.alfresco.event.node.Created";
    private static final String PEER_ASSOC_CREATED = "org.alfresco.event.assoc.peer.Created";

    private static final RepoEvent<?> CONTENT_CREATED = event(NODE_CREATED, NodeResource.builder().setNodeType("cm:content").build());

    @Test
    public void shouldReadPeerAssociationEventHeadersFromTheEvent()
    {
        final RepoEvent<?> event = event(PEER_ASSOC_CREATED, new PeerAssociationResource("source", "target", "cm:references"));

        assertEquals(Map.of(
                Event2MessageHeaders.EVENT_TYPE, PEER_ASSOC_CREATED,
                Event2MessageHeaders.ASSOC_TYPE, "cm:references",
                Event2MessageHeaders.LEGACY_FILTER_MATCH, false),
                Event2MessageHeaders.forEvent(event).build());
    }

    @Test
    public void shouldLeaveOutValuesMissingFromTheEvent()
    {
        final RepoEvent<?> withoutData = RepoEvent.builder().setId("id").build();
        final RepoEvent<?> withoutNodeType = event(NODE_CREATED, NodeResource.builder().build());

        assertEquals(Map.of(Event2MessageHeaders.LEGACY_FILTER_MATCH, false),
                Event2MessageHeaders.forEvent(withoutData).build());
        assertEquals(Map.of(
                Event2MessageHeaders.EVENT_TYPE, NODE_CREATED,
                Event2MessageHeaders.LEGACY_FILTER_MATCH, false),
                Event2MessageHeaders.forEvent(withoutNodeType).build());
    }

    @Test
    public void shouldSortAspectsAndDropDuplicates()
    {
        final Map<String, Object> headers = Event2MessageHeaders.forEvent(CONTENT_CREATED)
                .aspects(List.of("sys:hidden", "cm:titled", "cm:auditable", "cm:titled"))
                .build();

        assertEquals(",cm:auditable,cm:titled,sys:hidden,", headers.get(Event2MessageHeaders.ASPECTS));
    }

    @Test
    public void shouldLeaveOutUnknownAddedValues()
    {
        final Map<String, Object> expected = Event2MessageHeaders.forEvent(CONTENT_CREATED).build();

        assertEquals(expected, Event2MessageHeaders.forEvent(CONTENT_CREATED)
                .user(null)
                .nodeTypeHierarchy(null)
                .aspects(null)
                .build());
        assertEquals(expected, Event2MessageHeaders.forEvent(CONTENT_CREATED)
                .nodeTypeHierarchy(List.of())
                .aspects(Set.of())
                .build());
        assertEquals(expected, Event2MessageHeaders.forEvent(CONTENT_CREATED)
                .aspects(Arrays.asList(null, null))
                .build());
    }

    static <R extends Resource> RepoEvent<EventData<R>> event(String type, R resource)
    {
        return RepoEvent.<EventData<R>> builder()
                .setId("id")
                .setType(type)
                .setData(EventData.<R> builder().setResource(resource).build())
                .build();
    }
}
