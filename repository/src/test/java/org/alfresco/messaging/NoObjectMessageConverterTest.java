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
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.jms.ObjectMessage;

import org.apache.activemq.command.ActiveMQBytesMessage;
import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.junit.Test;
import org.springframework.jms.support.converter.MessageConversionException;

public class NoObjectMessageConverterTest
{
    private final NoObjectMessageConverter converter = new NoObjectMessageConverter();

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
        ObjectMessage message = mock(ObjectMessage.class);
        when(message.getJMSMessageID()).thenReturn("ID:test-1");
        when(message.getJMSDestination()).thenReturn(new ActiveMQQueue("acs-repo-rendition-events"));

        MessageConversionException refused = assertThrows(MessageConversionException.class, () -> converter.fromMessage(message));

        assertTrue(refused.getMessage(), refused.getMessage().startsWith("Refused ObjectMessage ID:test-1 on queue://acs-repo-rendition-events: "));
        verify(message, never()).getObject();
    }
}
