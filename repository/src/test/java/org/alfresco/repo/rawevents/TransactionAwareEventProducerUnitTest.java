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
package org.alfresco.repo.rawevents;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.jms.Destination;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.command.ActiveMQQueue;
import org.junit.Test;
import org.mockito.ArgumentMatcher;
import org.springframework.transaction.support.TransactionTemplate;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.messaging.EventMessage;
import org.alfresco.messaging.EventMessageConverter;
import org.alfresco.messaging.EventMessageFactory;
import org.alfresco.messaging.EventMessageSender;
import org.alfresco.messaging.MessagingTestConfiguration;

public class TransactionAwareEventProducerUnitTest
{
    private static final Destination QUEUE = new ActiveMQQueue("queue");

    private final EventMessageSender sender = mock(EventMessageSender.class);
    private final EventMessageFactory messageFactory = new EventMessageFactory(new ObjectMapper());
    private final TransactionAwareEventProducer producer = new TransactionAwareEventProducer(messageFactory, sender);
    private final TransactionTemplate transaction = new MessagingTestConfiguration().transactionTemplate();

    @Test
    public void eventsAreSentAfterCommit()
    {
        transaction.executeWithoutResult(status -> {
            producer.send(QUEUE, "first");
            producer.send(QUEUE, "second");
            verifyNoInteractions(sender);
        });

        verify(sender, times(2)).send(argThat(sentTo(QUEUE)));
    }

    @Test
    public void theMessagesOfACommittedTransactionAreSentCommittedAsOneBatch()
    {
        List<Runnable> batches = new ArrayList<>();
        TransactionAwareEventProducer deferring = new TransactionAwareEventProducer(messageFactory, sender) {
            @Override
            protected void sendCommitted(Runnable sends)
            {
                batches.add(sends);
            }
        };

        transaction.executeWithoutResult(status -> {
            deferring.send(QUEUE, "first");
            deferring.send(QUEUE, "second");
        });
        verifyNoInteractions(sender);
        assertEquals(1, batches.size());

        batches.get(0).run();
        verify(sender, times(2)).send(argThat(sentTo(QUEUE)));
    }

    @Test
    public void eventSentToADestinationKeepsItsHeaders()
    {
        Destination replies = new ActiveMQQueue("replies");

        transaction.executeWithoutResult(status -> producer.send(replies, "reply", Map.of(EventMessageConverter.JMS_CORRELATION_ID, "request-1")));

        verify(sender).send(argThat(message -> message.destination().equals(replies) && "request-1".equals(message.headers().get(EventMessageConverter.JMS_CORRELATION_ID))));
    }

    @Test
    public void eventsAreNotSentAfterRollback()
    {
        transaction.executeWithoutResult(status -> {
            producer.send(QUEUE, "event");
            status.setRollbackOnly();
        });

        verifyNoInteractions(sender);
    }

    @Test
    public void eventThatCannotBeWrittenDoesNotFailTheTransactionOrStopTheNextOne()
    {
        transaction.executeWithoutResult(status -> {
            producer.send(QUEUE, new UnwritableEvent());
            producer.send(QUEUE, "next");
        });

        verify(sender).send(argThat(message -> "next".equals(message.body())));
        verifyNoMoreInteractions(sender);
    }

    @Test
    public void headersAreTakenWhenTheEventIsSent()
    {
        Map<String, Object> headers = new HashMap<>(Map.of(EventMessageConverter.JMS_CORRELATION_ID, "request-1"));

        transaction.executeWithoutResult(status -> {
            producer.send(QUEUE, "reply", headers);
            headers.put(EventMessageConverter.JMS_CORRELATION_ID, "changed");
        });

        verify(sender).send(argThat(message -> "request-1".equals(message.headers().get(EventMessageConverter.JMS_CORRELATION_ID))));
    }

    @Test
    public void failedSendDoesNotStopTheNextOne()
    {
        Destination first = new ActiveMQQueue("first");
        doThrow(new AlfrescoRuntimeException("Not sent in a test")).when(sender).send(argThat(sentTo(first)));

        transaction.executeWithoutResult(status -> {
            producer.send(first, "event");
            producer.send(new ActiveMQQueue("second"), "event");
        });

        verify(sender).send(argThat(sentTo(new ActiveMQQueue("second"))));
    }

    private static ArgumentMatcher<EventMessage> sentTo(Destination destination)
    {
        return message -> message != null && message.destination().equals(destination);
    }

    /** No mapper can write it: its only property throws. */
    public static class UnwritableEvent
    {
        public String getName()
        {
            throw new IllegalStateException("Not written in a test");
        }
    }
}
