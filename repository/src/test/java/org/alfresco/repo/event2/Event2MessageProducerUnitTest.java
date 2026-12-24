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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.alfresco.repo.rawevents.AbstractEventProducer.AMQP_UNKNOWN;
import static org.alfresco.repo.rawevents.AbstractEventProducer.JMS_AMQP_MESSAGE_FORMAT;

import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ExchangePattern;
import org.apache.camel.ProducerTemplate;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

public class Event2MessageProducerUnitTest
{
    private static final String ENDPOINT = "amqp:topic:alfresco.repo.event2";
    private static final String EVENT_JSON = "{\"id\":\"id\",\"type\":\"org.alfresco.event.node.Created\"}";
    private static final RepoEvent<?> EVENT = Event2MessageHeadersUnitTest.event("org.alfresco.event.node.Created",
            NodeResource.builder().setNodeType("cm:content").build());

    private ProducerTemplate camelProducer;
    private ObjectMapper objectMapper;
    private Event2MessageProducer event2MessageProducer;

    @Before
    public void setUp() throws Exception
    {
        camelProducer = mock(ProducerTemplate.class);
        objectMapper = mock(ObjectMapper.class);
        when(objectMapper.writeValueAsString(EVENT)).thenReturn(EVENT_JSON);

        event2MessageProducer = new Event2MessageProducer();
        event2MessageProducer.setProducer(camelProducer);
        event2MessageProducer.setEndpoint(ENDPOINT);
        event2MessageProducer.setObjectMapper(objectMapper);
    }

    @Test
    public void shouldSendJsonUnchangedWithItsHeaders() throws Exception
    {
        final Map<String, Object> headers = Map.of(Event2MessageHeaders.EVENT_TYPE, "org.alfresco.event.node.Created",
                Event2MessageHeaders.LEGACY_FILTER_MATCH, true);

        event2MessageProducer.sendJson(EVENT_JSON, headers);

        final Map<String, Object> expected = new HashMap<>(headers);
        expected.put(JMS_AMQP_MESSAGE_FORMAT, AMQP_UNKNOWN);
        assertEquals(expected, sentHeaders(EVENT_JSON));
        verify(objectMapper, never()).writeValueAsString(any());
    }

    @Test
    public void shouldSendPlainEventWithoutEvent2HeadersAsBefore()
    {
        event2MessageProducer.send((Object) EVENT);

        assertEquals(Map.of(JMS_AMQP_MESSAGE_FORMAT, AMQP_UNKNOWN), sentHeaders(EVENT_JSON));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sentHeaders(String expectedBody)
    {
        final ArgumentCaptor<Map<String, Object>> headers = ArgumentCaptor.forClass(Map.class);
        verify(camelProducer).sendBodyAndHeaders(eq(ENDPOINT), eq(ExchangePattern.InOnly), eq(expectedBody), headers.capture());
        return headers.getValue();
    }
}
