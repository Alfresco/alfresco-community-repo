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

public class EventMessageConverterTest
{
    private static final ActiveMQQueue QUEUE = new ActiveMQQueue("queue");

    @Test
    public void bodyBecomesTheText() throws Exception
    {
        TextMessage message = toMessage(new EventMessage(QUEUE, "{\"id\":1}", Map.of()));

        assertEquals("{\"id\":1}", message.getText());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void correlationIdAndReplyToSetTheMessageFieldsAndOtherHeadersBecomeProperties() throws Exception
    {
        ActiveMQQueue replyTo = new ActiveMQQueue("reply");
        Map<String, Object> headers = new HashMap<>();
        headers.put(EventMessageConverter.JMS_CORRELATION_ID, "request-1");
        headers.put(EventMessageConverter.JMS_REPLY_TO, replyTo);
        headers.put("custom", 7);
        headers.put("empty", null);

        TextMessage message = toMessage(new EventMessage(QUEUE, "event", headers));

        assertEquals("request-1", message.getJMSCorrelationID());
        assertEquals(replyTo, message.getJMSReplyTo());
        assertEquals(7, message.getObjectProperty("custom"));
        assertEquals(Set.of("custom"), new HashSet<>(Collections.list((Enumeration<String>) message.getPropertyNames())));
    }

    private static TextMessage toMessage(EventMessage eventMessage) throws JMSException
    {
        return EventMessageConverter.toTextMessage(eventMessage, session());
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
