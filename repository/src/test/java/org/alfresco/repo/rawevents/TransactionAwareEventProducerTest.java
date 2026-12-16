/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2018 Alfresco Software Limited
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
package org.alfresco.repo.rawevents;

import java.util.List;
import jakarta.jms.Message;
import jakarta.jms.Queue;
import jakarta.jms.TextMessage;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.command.ActiveMQQueue;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import org.alfresco.messaging.JmsTestClient;
import org.alfresco.repo.rawevents.types.EventType;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.repo.transaction.RetryingTransactionHelper;
import org.alfresco.util.BaseSpringTest;
import org.alfresco.util.GUID;

/**
 * Provides a base set of tests for {@link TransactionAwareEventProducer}
 *
 * @author Cristian Turlica
 */
public class TransactionAwareEventProducerTest extends BaseSpringTest
{

    @Autowired
    private RetryingTransactionHelper retryingTransactionHelper;
    @Autowired
    private TransactionAwareEventProducer eventProducer;
    @Autowired
    @Qualifier("alfrescoEventObjectMapper") private ObjectMapper messagingObjectMapper;

    @Test
    public void send() throws Exception
    {
        Queue queue = new ActiveMQQueue(this.getClass().getSimpleName() + "." + GUID.generate());
        String endpointUri = "jms:" + queue.getQueueName();

        String stringMessage = "stringMessage";
        OnContentUpdatePolicyEvent objectMessage = new OnContentUpdatePolicyEvent();
        objectMessage.setId(GUID.generate());
        objectMessage.setType(EventType.CONTENT_UPDATED.toString());
        objectMessage.setTimestamp(System.currentTimeMillis());

        try (JmsTestClient client = JmsTestClient.connectToRepositoryBroker(applicationContext))
        {
            retryingTransactionHelper.doInTransaction(() -> {
                eventProducer.send(endpointUri, stringMessage);
                eventProducer.send(endpointUri, objectMessage);

                // Events are sent only on transaction commit.
                assertNull(client.receive(queue, 500));
                return null;
            });

            List<Message> sent = client.receiveAll(queue, 5000, 500);
            assertEquals(2, sent.size());

            assertEquals(stringMessage, ((TextMessage) sent.get(0)).getText());

            OnContentUpdatePolicyEvent objectMessageSent = messagingObjectMapper.readValue(((TextMessage) sent.get(1)).getText(), OnContentUpdatePolicyEvent.class);
            assertEquals(objectMessage.getId(), objectMessageSent.getId());
            assertEquals(objectMessage.getType(), objectMessageSent.getType());
            assertEquals(objectMessage.getTimestamp(), objectMessageSent.getTimestamp());
        }
    }
}
