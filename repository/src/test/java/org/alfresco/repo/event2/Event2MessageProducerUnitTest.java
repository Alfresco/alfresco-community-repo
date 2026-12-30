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

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.alfresco.messaging.EventMessageFactory.AMQP_UNKNOWN;
import static org.alfresco.messaging.EventMessageFactory.JMS_AMQP_MESSAGE_FORMAT;

import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.command.ActiveMQTopic;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import org.alfresco.messaging.EventMessage;
import org.alfresco.messaging.EventMessageFactory;
import org.alfresco.messaging.EventMessageSender;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

public class Event2MessageProducerUnitTest
{
    private static final ActiveMQTopic TOPIC = new ActiveMQTopic("alfresco.repo.event2");
    private static final String EVENT_JSON = "{\"id\":\"id\",\"type\":\"org.alfresco.event.node.Created\"}";
    private static final RepoEvent<?> EVENT = Event2MessageHeadersUnitTest.event("org.alfresco.event.node.Created",
            NodeResource.builder().setNodeType("cm:content").build());
    private static final Map<String, Object> HEADERS = Map.of(Event2MessageHeaders.EVENT_TYPE, "org.alfresco.event.node.Created",
            Event2MessageHeaders.LEGACY_FILTER_MATCH, true);

    private EventMessageSender sender;
    private ObjectMapper objectMapper;
    private Event2MessageProducer event2MessageProducer;

    @Before
    public void setUp() throws Exception
    {
        sender = mock(EventMessageSender.class);
        objectMapper = mock(ObjectMapper.class);
        when(objectMapper.writeValueAsString(EVENT)).thenReturn(EVENT_JSON);

        event2MessageProducer = new Event2MessageProducer(new EventMessageFactory(objectMapper), sender, TOPIC);
    }

    @Test
    public void shouldSendEventWithItsHeaders()
    {
        event2MessageProducer.send(new Event2Message(EVENT, HEADERS));

        assertEquals(withMessageFormat(HEADERS), sentMessage(EVENT_JSON).headers());
    }

    @Test
    public void shouldSendJsonUnchangedWithItsHeaders() throws Exception
    {
        event2MessageProducer.sendJson(EVENT_JSON, HEADERS);

        assertEquals(withMessageFormat(HEADERS), sentMessage(EVENT_JSON).headers());
        verify(objectMapper, never()).writeValueAsString(any());
    }

    @Test
    public void shouldSendJsonWithoutHeaders()
    {
        event2MessageProducer.sendJson(EVENT_JSON, null);

        assertEquals(withMessageFormat(Map.of()), sentMessage(EVENT_JSON).headers());
    }

    @Test
    public void shouldSendPlainEventWithoutEvent2HeadersAsBefore()
    {
        event2MessageProducer.send((Object) EVENT);

        assertEquals(withMessageFormat(Map.of()), sentMessage(EVENT_JSON).headers());
    }

    private static Map<String, Object> withMessageFormat(Map<String, Object> headers)
    {
        final Map<String, Object> expected = new HashMap<>(headers);
        expected.put(JMS_AMQP_MESSAGE_FORMAT, AMQP_UNKNOWN);
        return expected;
    }

    private EventMessage sentMessage(String expectedBody)
    {
        final ArgumentCaptor<EventMessage> message = ArgumentCaptor.forClass(EventMessage.class);
        verify(sender).send(message.capture());
        assertEquals(TOPIC, message.getValue().destination());
        assertEquals(expectedBody, message.getValue().body());
        return message.getValue();
    }
}
