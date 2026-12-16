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
package org.alfresco.messaging;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import jakarta.jms.Destination;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.alfresco.error.AlfrescoRuntimeException;

/**
 * Turns events into {@link EventMessage}s. An event that is not a {@link String} is written as JSON by the <code>ObjectMapper</code>. Every message carries the {@link #JMS_AMQP_MESSAGE_FORMAT} property, and the headers are mapped as {@link EventMessage} describes.
 */
public class EventMessageFactory
{
    public static final String JMS_AMQP_MESSAGE_FORMAT = "JMS_AMQP_MESSAGE_FORMAT";
    public static final short AMQP_UNKNOWN = 0;

    private final ObjectMapper objectMapper;

    public EventMessageFactory(ObjectMapper objectMapper)
    {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    /**
     * @param endpointUri
     *            see {@link JmsDestinations#resolve(String)}
     * @throws AlfrescoRuntimeException
     *             if the endpoint is not supported or the event cannot be written as JSON
     */
    public EventMessage create(String endpointUri, Object event, Map<String, Object> headers)
    {
        Destination destination;
        try
        {
            destination = JmsDestinations.resolve(endpointUri);
        }
        catch (IllegalArgumentException e)
        {
            throw new AlfrescoRuntimeException("Could not send an event to '" + endpointUri + "'", e);
        }
        return create(destination, event, headers);
    }

    /**
     * @throws AlfrescoRuntimeException
     *             if the event cannot be written as JSON
     */
    public EventMessage create(Destination destination, Object event, Map<String, Object> headers)
    {
        var text = toText(event);
        var headersWithMessageFormat = withMessageFormat(headers);
        return new EventMessage(destination, text, headersWithMessageFormat);
    }

    private String toText(Object event)
    {
        if (event instanceof String text)
        {
            return text;
        }
        try
        {
            return objectMapper.writeValueAsString(event);
        }
        catch (JsonProcessingException e)
        {
            throw new AlfrescoRuntimeException("Could not write an event of type " + event.getClass().getName() + " as JSON", e);
        }
    }

    private static Map<String, Object> withMessageFormat(Map<String, Object> headers)
    {
        Map<String, Object> messageHeaders = headers == null ? new HashMap<>() : new HashMap<>(headers);
        messageHeaders.put(JMS_AMQP_MESSAGE_FORMAT, AMQP_UNKNOWN);
        return messageHeaders;
    }
}
