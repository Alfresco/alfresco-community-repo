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
package org.alfresco.repo.event2;

import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Destination;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.alfresco.repo.event.v1.model.RepoEvent;
import org.alfresco.repo.event2.AbstractContextAwareRepoEvent.RepoEventContainer;

/**
 * Subscribes to the repo event2 topic and adds every event it receives to a {@link RepoEventContainer}, until it is closed.
 */
public final class RepoEventSubscriber implements AutoCloseable
{
    private final Connection connection;

    public RepoEventSubscriber(ConnectionFactory connectionFactory, Destination topic, ObjectMapper objectMapper, RepoEventContainer container)
            throws JMSException
    {
        this(connectionFactory, topic, null, objectMapper, container);
    }

    /**
     * @param messageSelector
     *            JMS message selector on the message headers; {@code null} receives every event
     */
    public RepoEventSubscriber(ConnectionFactory connectionFactory, Destination topic, String messageSelector, ObjectMapper objectMapper,
            RepoEventContainer container) throws JMSException
    {
        connection = connectionFactory.createConnection();
        try
        {
            Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
            session.createConsumer(topic, messageSelector).setMessageListener(message -> container.add(read(message, objectMapper)));
            connection.start();
        }
        catch (JMSException | RuntimeException e)
        {
            connection.close();
            throw e;
        }
    }

    private static RepoEvent<?> read(Message message, ObjectMapper objectMapper)
    {
        try
        {
            return objectMapper.readValue(((TextMessage) message).getText(), RepoEvent.class);
        }
        catch (Exception e)
        {
            throw new IllegalStateException("Not a repo event: " + message, e);
        }
    }

    @Override
    public void close() throws JMSException
    {
        connection.close();
    }
}
