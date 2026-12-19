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

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import jakarta.jms.Destination;
import jakarta.jms.JMSException;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;

/**
 * A text message to send: its destination, body and headers. It does not change, so it can be kept until a transaction commits and sent again after a failed attempt.
 * <p>
 * Headers become message properties, except {@link #JMS_CORRELATION_ID} (a String) and {@link #JMS_REPLY_TO} (a {@link Destination}), which set the message fields of the same name. A header without a value is left out.
 */
public final class EventMessage
{
    public static final String JMS_CORRELATION_ID = "JMSCorrelationID";
    public static final String JMS_REPLY_TO = "JMSReplyTo";

    private final Destination destination;
    private final String body;
    private final Map<String, Object> headers;

    /**
     * @param headers
     *            copied, may be null
     */
    public EventMessage(Destination destination, String body, Map<String, Object> headers)
    {
        this.destination = Objects.requireNonNull(destination, "destination");
        this.body = Objects.requireNonNull(body, "body");
        this.headers = headers == null ? Map.of() : Collections.unmodifiableMap(new HashMap<>(headers));
    }

    public Destination getDestination()
    {
        return destination;
    }

    public String getBody()
    {
        return body;
    }

    public Map<String, Object> getHeaders()
    {
        return headers;
    }

    public TextMessage toTextMessage(Session session) throws JMSException
    {
        TextMessage message = session.createTextMessage(body);
        for (Map.Entry<String, Object> header : headers.entrySet())
        {
            Object value = header.getValue();
            if (value == null)
            {
                continue;
            }
            switch (header.getKey())
            {
            case JMS_CORRELATION_ID -> message.setJMSCorrelationID((String) value);
            case JMS_REPLY_TO -> message.setJMSReplyTo((Destination) value);
            default -> message.setObjectProperty(header.getKey(), value);
            }
        }
        return message;
    }

    @Override
    public String toString()
    {
        return "EventMessage[destination=" + destination + ", headers=" + headers + "]";
    }
}
