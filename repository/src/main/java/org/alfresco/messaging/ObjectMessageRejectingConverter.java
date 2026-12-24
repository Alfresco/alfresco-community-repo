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
import jakarta.jms.Session;

import org.apache.activemq.command.ActiveMQMessage;
import org.springframework.jms.support.converter.MessageConversionException;
import org.springframework.jms.support.converter.SimpleMessageConverter;
import org.springframework.util.StringUtils;

/**
 * Converts messages as {@link SimpleMessageConverter} does, but without {@link ObjectMessage}s. A received one is refused without reading its payload, so a message on a queue the repository consumes cannot make it deserialize objects. A {@link Serializable} object, such as a listener's reply, is not turned into one.
 */
public class ObjectMessageRejectingConverter extends SimpleMessageConverter
{
    private static final String MESSAGE = "Refused ObjectMessage %s on %s from %s%s: ObjectMessages are not supported";

    @Override
    protected Serializable extractSerializableFromMessage(ObjectMessage message) throws JMSException
    {
        var msg = MESSAGE.formatted(message.getJMSMessageID(), message.getJMSDestination(), producer(message), user(message));
        throw new MessageConversionException(msg);
    }

    @Override
    protected ObjectMessage createMessageForSerializable(Serializable object, Session session)
    {
        throw new MessageConversionException("Refused to send a " + object.getClass().getName() + " as an ObjectMessage: ObjectMessages are not supported");
    }

    private static String producer(ObjectMessage message)
    {
        if (message instanceof ActiveMQMessage activeMqMessage && activeMqMessage.getProducerId() != null)
        {
            return "producer " + activeMqMessage.getProducerId();
        }
        return "an unknown producer";
    }

    private static String user(ObjectMessage message) throws JMSException
    {
        String user = message.getStringProperty("JMSXUserID");
        return StringUtils.hasText(user) ? " as user " + user : "";
    }
}
