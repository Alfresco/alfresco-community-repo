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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.apache.activemq.command.ActiveMQQueue;
import org.junit.Test;

public class EventMessageTest
{
    private static final ActiveMQQueue QUEUE = new ActiveMQQueue("queue");

    @Test
    public void headersAreCopied()
    {
        Map<String, Object> headers = new HashMap<>();
        headers.put("custom", 7);
        EventMessage message = new EventMessage(QUEUE, "event", headers);

        headers.put("custom", 8);

        assertEquals(Map.of("custom", 7), message.headers());
    }

    @Test
    public void describesTheHeadersByNameOnly()
    {
        String text = new EventMessage(QUEUE, "event", Map.of("custom", "header-value")).toString();

        assertTrue(text, text.contains("custom"));
        assertFalse(text, text.contains("header-value"));
    }
}
