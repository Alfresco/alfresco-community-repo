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

import java.util.Map;
import java.util.Objects;
import jakarta.jms.Destination;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import org.alfresco.messaging.EventMessage;
import org.alfresco.messaging.EventMessageFactory;
import org.alfresco.messaging.EventMessageSender;

/**
 * Sends repo event2 events to the configured destination.
 */
public class Event2MessageProducer
{
    private static final Log LOGGER = LogFactory.getLog(Event2MessageProducer.class);

    private final EventMessageFactory messageFactory;
    private final EventMessageSender sender;
    private final Destination destination;

    public Event2MessageProducer(EventMessageFactory messageFactory, EventMessageSender sender, Destination destination)
    {
        this.messageFactory = Objects.requireNonNull(messageFactory, "messageFactory");
        this.sender = Objects.requireNonNull(sender, "sender");
        this.destination = Objects.requireNonNull(destination, "destination");
    }

    public void send(Object event)
    {
        sendWithHeaders(event, Map.of());
    }

    /**
     * Sends an event with its JMS headers ({@link Event2MessageHeaders}).
     *
     * @param message
     *            the event and the headers worked out when it was created
     */
    public void send(Event2Message message)
    {
        sendWithHeaders(message.getEvent(), message.getHeaders());
    }

    /**
     * Sends an event that is already JSON, e.g. read back from the Enterprise outbox, with its JMS headers.
     *
     * @param eventJson
     *            the event as JSON, sent unchanged
     * @param headers
     *            the headers worked out when the event was created; may be {@code null}
     */
    public void sendJson(String eventJson, Map<String, Object> headers)
    {
        sendWithHeaders(eventJson, headers);
    }

    private void sendWithHeaders(Object event, Map<String, Object> headers)
    {
        EventMessage eventMessage = messageFactory.create(destination, event, headers);
        if (LOGGER.isDebugEnabled())
        {
            LOGGER.debug("Sending event2 message to " + destination + " with headers " + eventMessage.headers());
        }
        sender.send(eventMessage);
    }
}
