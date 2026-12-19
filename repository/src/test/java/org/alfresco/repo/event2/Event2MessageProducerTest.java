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

import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.command.ActiveMQTopic;
import org.junit.Test;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.messaging.EventMessageFactory;
import org.alfresco.messaging.EventMessageSender;

public class Event2MessageProducerTest
{
    private static final String ENDPOINT = "amqp:topic:alfresco.repo.event2";

    private final EventMessageSender sender = mock(EventMessageSender.class);
    private final EventMessageFactory messageFactory = new EventMessageFactory(new ObjectMapper());

    @Test
    public void eventIsSentToTheEndpointResolvedAtStartup()
    {
        new Event2MessageProducer(messageFactory, sender, ENDPOINT).send("event");

        verify(sender).send(argThat(message -> message.getDestination().equals(new ActiveMQTopic("alfresco.repo.event2"))));
    }

    @Test
    public void failedSendFailsTheCaller()
    {
        doThrow(new AlfrescoRuntimeException("Not sent in a test")).when(sender).send(any());
        Event2MessageProducer producer = new Event2MessageProducer(messageFactory, sender, ENDPOINT);

        assertThrows(AlfrescoRuntimeException.class, () -> producer.send("event"));
    }

    @Test
    public void unsupportedEndpointStopsStartup()
    {
        assertThrows(IllegalArgumentException.class, () -> new Event2MessageProducer(messageFactory, sender, ENDPOINT + "?unknown=option"));
        assertThrows(NullPointerException.class, () -> new Event2MessageProducer(messageFactory, sender, null));
    }
}
