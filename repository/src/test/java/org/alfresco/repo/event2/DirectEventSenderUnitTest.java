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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.Optional;

import org.junit.Before;
import org.junit.Test;

import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

public class DirectEventSenderUnitTest
{
    private static final RepoEvent<?> EVENT = Event2MessageHeadersUnitTest.event("org.alfresco.event.node.Created",
            NodeResource.builder().setNodeType("cm:content").build());

    private Event2MessageProducer event2MessageProducer;
    private DirectEventSender eventSender;

    @Before
    public void setUp()
    {
        event2MessageProducer = mock(Event2MessageProducer.class);
        eventSender = new DirectEventSender(event2MessageProducer);
    }

    @Test
    public void shouldSendMessageWithItsHeaders()
    {
        final Event2Message message = new Event2Message(EVENT, Event2MessageHeaders.forEvent(EVENT).user("admin").build());

        eventSender.acceptMessage(() -> Optional.of(message));

        verify(event2MessageProducer).send(message.getEvent(), message.getHeaders());
    }
}
