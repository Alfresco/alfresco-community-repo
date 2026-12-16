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

import java.io.Serializable;
import jakarta.jms.JMSException;
import jakarta.jms.ObjectMessage;

import org.springframework.jms.support.converter.MessageConversionException;
import org.springframework.jms.support.converter.SimpleMessageConverter;

/**
 * Converts received messages as {@link SimpleMessageConverter} does, but refuses an {@link ObjectMessage} without reading its payload, so a message on a queue the repository consumes cannot make it deserialize objects. The listener then fails, and ActiveMQ redelivers the message and finally moves it to its dead letter queue.
 */
public class NoObjectMessageConverter extends SimpleMessageConverter
{
    @Override
    protected Serializable extractSerializableFromMessage(ObjectMessage message) throws JMSException
    {
        throw new MessageConversionException("Refused ObjectMessage " + message.getJMSMessageID() + " on " + message.getJMSDestination()
                + ": the repository accepts only text and bytes messages, because reading an ObjectMessage deserializes Java objects."
                + " The broker redelivers it and then moves it to its dead letter queue. Send the message as text.");
    }
}
