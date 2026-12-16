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
import static org.junit.Assert.assertThrows;

import static org.alfresco.messaging.EventMessageFactory.AMQP_UNKNOWN;
import static org.alfresco.messaging.EventMessageFactory.JMS_AMQP_MESSAGE_FORMAT;

import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTopic;
import org.junit.Test;

import org.alfresco.error.AlfrescoRuntimeException;

public class EventMessageFactoryTest
{
    private static final ActiveMQQueue QUEUE = new ActiveMQQueue("queue");

    private final EventMessageFactory factory = new EventMessageFactory(new ObjectMapper());

    @Test
    public void objectIsWrittenAsJsonAndStringUnchanged()
    {
        EventMessage object = factory.create("jms:queue", Map.of("key", "value"), null);
        EventMessage text = factory.create("amqp:topic:topic", "{not json", null);

        assertEquals(QUEUE, object.getDestination());
        assertEquals("{\"key\":\"value\"}", object.getBody());
        assertEquals(new ActiveMQTopic("topic"), text.getDestination());
        assertEquals("{not json", text.getBody());
    }

    @Test
    public void messageCarriesTheCallersHeadersAndTheAmqpMessageFormat()
    {
        Map<String, Object> headers = new HashMap<>();
        headers.put(EventMessage.JMS_CORRELATION_ID, "request-1");
        headers.put("custom", 7);

        EventMessage message = factory.create(QUEUE, "event", headers);

        assertEquals(Map.of(EventMessage.JMS_CORRELATION_ID, "request-1", "custom", 7, JMS_AMQP_MESSAGE_FORMAT, AMQP_UNKNOWN), message.getHeaders());
        assertEquals("The caller's headers changed", 2, headers.size());
    }

    @Test
    public void unsupportedEndpointIsRejected()
    {
        assertThrows(AlfrescoRuntimeException.class, () -> factory.create("mock:queue", "event", null));
    }

    @Test
    public void eventThatCannotBeWrittenAsJsonIsRejected()
    {
        assertThrows(AlfrescoRuntimeException.class, () -> factory.create(QUEUE, new Object(), null));
    }

    @Test
    public void anObjectMapperIsRequired()
    {
        assertThrows(NullPointerException.class, () -> new EventMessageFactory(null));
    }
}
