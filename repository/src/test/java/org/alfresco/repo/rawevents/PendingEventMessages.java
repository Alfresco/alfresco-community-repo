/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2026 Alfresco Software Limited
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
package org.alfresco.repo.rawevents;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.alfresco.messaging.EventMessage;
import org.alfresco.messaging.EventMessageFactory;
import org.alfresco.repo.rawevents.TransactionAwareEventProducer.PendingEvent;
import org.alfresco.repo.transaction.AlfrescoTransactionSupport;

/**
 * The events that {@link TransactionAwareEventProducer} holds until the current transaction commits, as the messages they become.
 */
public final class PendingEventMessages
{
    private static final EventMessageFactory MESSAGE_FACTORY = new EventMessageFactory(new ObjectMapper());

    private PendingEventMessages()
    {}

    public static List<EventMessage> getEventMessages()
    {
        List<PendingEvent> pending = AlfrescoTransactionSupport.getResource(TransactionAwareEventProducer.POST_TRANSACTION_PENDING_REQUESTS);
        return pending == null ? List.of() : pending.stream().map(PendingEventMessages::createEvent).toList();
    }

    private static EventMessage createEvent(PendingEvent pendingEvent)
    {
        return MESSAGE_FACTORY.create(pendingEvent.destination(), pendingEvent.event(), pendingEvent.headers());
    }
}
