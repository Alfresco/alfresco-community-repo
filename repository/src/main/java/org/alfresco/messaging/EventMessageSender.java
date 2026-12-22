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

import org.springframework.jms.core.JmsOperations;

import org.alfresco.error.AlfrescoRuntimeException;

/**
 * Sends {@link EventMessage}s to the broker, one attempt per message.
 */
public class EventMessageSender
{
    private final JmsOperations jmsOperations;

    public EventMessageSender(JmsOperations jmsOperations)
    {
        this.jmsOperations = jmsOperations;
    }

    /**
     * @throws AlfrescoRuntimeException
     *             if the message was not sent; the cause is the failure
     */
    public void send(EventMessage message)
    {
        try
        {
            jmsOperations.send(message.destination(), session -> EventMessageConverter.toTextMessage(message, session));
        }
        catch (RuntimeException e)
        {
            throw new AlfrescoRuntimeException("Could not send a message to " + message.destination(), e);
        }
    }
}
