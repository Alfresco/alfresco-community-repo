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
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import jakarta.jms.JMSException;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;

import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.junit.Test;

public class EventMessageTest
{
    private static final ActiveMQQueue QUEUE = new ActiveMQQueue("queue");

    @Test
    public void bodyIsSentAsText() throws Exception
    {
        TextMessage message = new EventMessage(QUEUE, "{\"id\":1}", null).toTextMessage(session());

        assertEquals("{\"id\":1}", message.getText());
        assertNull("The destination is set by the send", message.getJMSDestination());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void correlationIdAndReplyToSetTheMessageFieldsAndOtherHeadersBecomeProperties() throws Exception
    {
        ActiveMQQueue replyTo = new ActiveMQQueue("reply");
        Map<String, Object> headers = new HashMap<>();
        headers.put(EventMessage.JMS_CORRELATION_ID, "request-1");
        headers.put(EventMessage.JMS_REPLY_TO, replyTo);
        headers.put("custom", 7);
        headers.put("empty", null);

        TextMessage message = new EventMessage(QUEUE, "event", headers).toTextMessage(session());

        assertEquals("request-1", message.getJMSCorrelationID());
        assertEquals(replyTo, message.getJMSReplyTo());
        assertEquals(7, message.getObjectProperty("custom"));
        assertEquals(Set.of("custom"), new HashSet<>(Collections.list((Enumeration<String>) message.getPropertyNames())));
    }

    @Test
    public void headersAreCopied()
    {
        Map<String, Object> headers = new HashMap<>();
        headers.put("custom", 7);
        EventMessage message = new EventMessage(QUEUE, "event", headers);

        headers.put("custom", 8);

        assertEquals(Map.of("custom", 7), message.getHeaders());
    }

    private static Session session() throws JMSException
    {
        Session session = mock(Session.class);
        when(session.createTextMessage(any())).thenAnswer(invocation -> {
            ActiveMQTextMessage message = new ActiveMQTextMessage();
            message.setText(invocation.getArgument(0));
            return message;
        });
        return session;
    }
}
