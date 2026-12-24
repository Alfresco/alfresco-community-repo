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

import static java.nio.charset.StandardCharsets.UTF_8;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import jakarta.jms.ObjectMessage;
import jakarta.jms.Session;

import org.apache.activemq.command.ActiveMQBytesMessage;
import org.apache.activemq.command.ActiveMQObjectMessage;
import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.apache.activemq.command.MessageId;
import org.apache.activemq.command.ProducerId;
import org.junit.Test;
import org.springframework.jms.support.converter.MessageConversionException;

public class ObjectMessageRejectingConverterTest
{
    private final ObjectMessageRejectingConverter converter = new ObjectMessageRejectingConverter();

    @Test
    public void textIsReadAsAString() throws Exception
    {
        ActiveMQTextMessage message = new ActiveMQTextMessage();
        message.setText("{\"id\":1}");

        assertEquals("{\"id\":1}", converter.fromMessage(message));
    }

    @Test
    public void bytesAreReadAsAByteArray() throws Exception
    {
        ActiveMQBytesMessage message = new ActiveMQBytesMessage();
        message.writeBytes("{\"id\":1}".getBytes(UTF_8));
        message.reset();

        assertArrayEquals("{\"id\":1}".getBytes(UTF_8), (byte[]) converter.fromMessage(message));
    }

    @Test
    public void objectMessageIsRefusedWithoutDeserializingIt() throws Exception
    {
        ProducerId producer = new ProducerId("ID:client-host-51234-1797000000000-1:1:1");
        ActiveMQObjectMessage message = spy(new ActiveMQObjectMessage());
        message.setProducerId(producer);
        message.setMessageId(new MessageId(producer, 7));
        message.setJMSDestination(new ActiveMQQueue("acs-repo-rendition-events"));
        message.setUserID("alice");

        MessageConversionException refused = assertThrows(MessageConversionException.class, () -> converter.fromMessage(message));

        assertEquals("Refused ObjectMessage " + message.getJMSMessageID() + " on queue://acs-repo-rendition-events from producer " + producer
                + " as user alice: ObjectMessages are not supported", refused.getMessage());
        verify(message, never()).getObject();
    }

    @Test
    public void serializableObjectIsNotSentAsAnObjectMessage()
    {
        Session session = mock(Session.class);

        MessageConversionException refused = assertThrows(MessageConversionException.class, () -> converter.toMessage(new ArrayList<>(), session));

        assertEquals("Refused to send a java.util.ArrayList as an ObjectMessage: ObjectMessages are not supported", refused.getMessage());
        verifyNoInteractions(session);
    }

    @Test
    public void objectMessageFromAnotherProviderNamesNoProducer() throws Exception
    {
        ObjectMessage message = mock(ObjectMessage.class);
        when(message.getJMSMessageID()).thenReturn("ID:test-1");
        when(message.getJMSDestination()).thenReturn(new ActiveMQQueue("acs-repo-rendition-events"));

        MessageConversionException refused = assertThrows(MessageConversionException.class, () -> converter.fromMessage(message));

        assertEquals("Refused ObjectMessage ID:test-1 on queue://acs-repo-rendition-events from an unknown producer: ObjectMessages are not supported",
                refused.getMessage());
        verify(message, never()).getObject();
    }
}
