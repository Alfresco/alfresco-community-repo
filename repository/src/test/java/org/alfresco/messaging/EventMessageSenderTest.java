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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;

import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jms.UncategorizedJmsException;
import org.springframework.jms.core.JmsOperations;
import org.springframework.jms.core.MessageCreator;

import org.alfresco.error.AlfrescoRuntimeException;

public class EventMessageSenderTest
{
    private static final ActiveMQQueue QUEUE = new ActiveMQQueue("queue");
    private static final EventMessage MESSAGE = new EventMessage(QUEUE, "event", Map.of());

    private final JmsOperations jmsOperations = mock(JmsOperations.class);
    private final EventMessageSender sender = new EventMessageSender(jmsOperations);

    @Test
    public void messageIsSentAsTextToItsDestination() throws Exception
    {
        sender.send(MESSAGE);

        ArgumentCaptor<MessageCreator> creator = ArgumentCaptor.forClass(MessageCreator.class);
        verify(jmsOperations).send(eq(QUEUE), creator.capture());
        Session session = mock(Session.class);
        when(session.createTextMessage("event")).thenAnswer(invocation -> {
            ActiveMQTextMessage message = new ActiveMQTextMessage();
            message.setText(invocation.getArgument(0));
            return message;
        });
        assertEquals("event", ((TextMessage) creator.getValue().createMessage(session)).getText());
    }

    @Test
    public void failedSendIsReportedWithItsCauseAndNotRetried()
    {
        UncategorizedJmsException brokerDown = new UncategorizedJmsException("Broker down in a test");
        doThrow(brokerDown).doNothing().when(jmsOperations).send(eq(QUEUE), any(MessageCreator.class));

        AlfrescoRuntimeException failure = assertThrows(AlfrescoRuntimeException.class, () -> sender.send(MESSAGE));

        assertSame(brokerDown, failure.getCause());
        verify(jmsOperations).send(eq(QUEUE), any(MessageCreator.class));
    }
}
