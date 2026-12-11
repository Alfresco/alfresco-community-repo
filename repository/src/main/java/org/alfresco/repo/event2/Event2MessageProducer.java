/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2020 Alfresco Software Limited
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

import java.util.HashMap;
import java.util.Map;

import org.apache.camel.ExchangePattern;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.InitializingBean;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.repo.rawevents.AbstractEventProducer;
import org.alfresco.util.PropertyCheck;

/**
 * An Apache Camel implementation of a message producer for repo event2.
 *
 * @author Jamal Kaabi-Mofrad
 */
public class Event2MessageProducer extends AbstractEventProducer implements InitializingBean
{
    private static final Log LOGGER = LogFactory.getLog(Event2MessageProducer.class);

    @Override
    public void afterPropertiesSet() throws Exception
    {
        PropertyCheck.mandatory(this, "producer", this.producer);
        PropertyCheck.mandatory(this, "endpoint", this.endpoint);
        PropertyCheck.mandatory(this, "objectMapper", this.objectMapper);

        if (StringUtils.isEmpty(this.endpoint))
        {
            throw new IllegalArgumentException("Property 'endpoint' cannot be an empty string.");
        }
    }

    public void send(Object event)
    {
        send(this.endpoint, null, event, null);
    }

    /**
     * Sends an event with its JMS headers ({@link Event2MessageHeaders}).
     *
     * @param message
     *            the event and the headers worked out when it was created
     */
    public void send(Event2Message message)
    {
        send(this.endpoint, null, message.getEvent(), new HashMap<>(message.getHeaders()));
    }

    /**
     * Sends an event that is already JSON, e.g. read back from the Enterprise outbox, with its JMS headers.
     *
     * @param eventJson
     *            the event as JSON, sent unchanged
     * @param headers
     *            the headers worked out when the event was created; may be {@code null}
     */
    public void sendJson(String eventJson, Map<String, Object> headers)
    {
        send(this.endpoint, null, eventJson, headers == null ? null : new HashMap<>(headers));
    }

    @Override
    public void send(String endpointUri, ExchangePattern exchangePattern, Object event, Map<String, Object> headers)
    {
        try
        {
            if (!(event instanceof String))
            {
                event = this.objectMapper.writeValueAsString(event);
            }
            if (exchangePattern == null)
            {
                exchangePattern = ExchangePattern.InOnly;
            }

            final Map<String, Object> messageHeaders = this.addHeaders(headers);
            if (LOGGER.isDebugEnabled())
            {
                LOGGER.debug("Sending event2 message to " + endpointUri + " with headers " + messageHeaders);
            }
            this.producer.sendBodyAndHeaders(endpointUri, exchangePattern, event, messageHeaders);
        }
        catch (Exception e)
        {
            throw new AlfrescoRuntimeException(ERROR_SENDING, e);
        }
    }
}
