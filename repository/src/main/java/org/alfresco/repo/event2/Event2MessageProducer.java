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
import jakarta.jms.Destination;

import org.alfresco.messaging.EventMessage;
import org.alfresco.messaging.EventMessageFactory;
import org.alfresco.messaging.EventMessageSender;
import org.alfresco.messaging.JmsDestinations;

/**
 * Sends repo event2 events to the configured endpoint.
 */
public class Event2MessageProducer
{
    private final EventMessageFactory messageFactory;
    private final EventMessageSender sender;
    private final Destination destination;

    /**
     * @param endpoint
     *            see {@link JmsDestinations#resolve(String)}
     */
    public Event2MessageProducer(EventMessageFactory messageFactory, EventMessageSender sender, String endpoint)
    {
        this.messageFactory = Objects.requireNonNull(messageFactory, "messageFactory");
        this.sender = Objects.requireNonNull(sender, "sender");
        this.destination = JmsDestinations.resolve(Objects.requireNonNull(endpoint, "endpoint"));
    }

    public void send(Object event)
    {
        EventMessage eventMessage = messageFactory.create(destination, event, null);
        sender.send(eventMessage);
    }
}
