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

import static java.util.concurrent.TimeUnit.MILLISECONDS;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;

import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTextMessage;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.jms.JmsException;
import org.springframework.jms.UncategorizedJmsException;
import org.springframework.jms.core.JmsOperations;
import org.springframework.jms.core.MessageCreator;

import org.alfresco.error.AlfrescoRuntimeException;

public class EventMessageSenderTest
{
    private static final ActiveMQQueue QUEUE = new ActiveMQQueue("queue");
    private static final EventMessage MESSAGE = new EventMessage(QUEUE, "event", null);
    private static final long TIMEOUT_MS = 5000;

    private final JmsOperations jmsOperations = mock(JmsOperations.class);
    private final EventMessageSender sender = new EventMessageSender(jmsOperations, quickRetries());

    @Test
    public void messageIsSentAsTextToItsDestination() throws Exception
    {
        sender.send(MESSAGE);

        ArgumentCaptor<MessageCreator> creator = ArgumentCaptor.forClass(MessageCreator.class);
        verify(jmsOperations).send(eq(QUEUE), creator.capture());
        Session session = mock(Session.class);
        when(session.createTextMessage("event")).thenAnswer(invocation -> {
            ActiveMQTextMessage message = new ActiveMQTextMessage();
            message.setText(invocation.getArgument(0));
            return message;
        });
        assertEquals("event", ((TextMessage) creator.getValue().createMessage(session)).getText());
    }

    @Test
    public void sendFailingWithAJmsErrorIsRetriedUntilTheBrokerAcceptsIt()
    {
        doThrow(brokerDown()).doThrow(brokerDown()).doNothing().when(jmsOperations).send(eq(QUEUE), any(MessageCreator.class));

        sender.send(MESSAGE);

        verify(jmsOperations, times(3)).send(eq(QUEUE), any(MessageCreator.class));
    }

    @Test
    public void sendFailingWithAnotherErrorIsNotRetried()
    {
        IllegalStateException notJms = new IllegalStateException("Not a JMS error");
        doThrow(notJms).when(jmsOperations).send(eq(QUEUE), any(MessageCreator.class));

        AlfrescoRuntimeException failure = assertThrows(AlfrescoRuntimeException.class, () -> sender.send(MESSAGE));

        assertEquals(notJms, failure.getCause());
        verify(jmsOperations).send(eq(QUEUE), any(MessageCreator.class));
    }

    @Test
    public void stopEndsTheRetriesOfASendInProgress() throws Exception
    {
        doThrow(brokerDown()).when(jmsOperations).send(eq(QUEUE), any(MessageCreator.class));
        CompletableFuture<Void> send = CompletableFuture.runAsync(() -> sender.send(MESSAGE));
        verify(jmsOperations, timeout(TIMEOUT_MS).atLeastOnce()).send(eq(QUEUE), any(MessageCreator.class));

        sender.stop();

        ExecutionException failure = assertThrows(ExecutionException.class, () -> send.get(TIMEOUT_MS, MILLISECONDS));
        assertTrue(failure.getCause() instanceof AlfrescoRuntimeException);
        assertTrue(failure.getCause().getCause() instanceof EventSenderStoppedException);
    }

    @Test
    public void sendAfterStopFailsWithoutTryingTheBroker()
    {
        sender.stop();

        AlfrescoRuntimeException failure = assertThrows(AlfrescoRuntimeException.class, () -> sender.send(MESSAGE));

        assertTrue(failure.getCause() instanceof EventSenderStoppedException);
        verifyNoInteractions(jmsOperations);
    }

    @Test
    public void interruptEndsTheRetriesAndKeepsTheInterruptFlag() throws Exception
    {
        doThrow(brokerDown()).when(jmsOperations).send(eq(QUEUE), any(MessageCreator.class));
        AtomicBoolean interruptedAfterwards = new AtomicBoolean();
        Thread sending = new Thread(() -> {
            assertThrows(AlfrescoRuntimeException.class, () -> sender.send(MESSAGE));
            interruptedAfterwards.set(Thread.currentThread().isInterrupted());
        });
        sending.start();
        verify(jmsOperations, timeout(TIMEOUT_MS).atLeastOnce()).send(eq(QUEUE), any(MessageCreator.class));

        sending.interrupt();
        sending.join(TIMEOUT_MS);

        assertFalse("Still retrying", sending.isAlive());
        assertTrue("Interrupt flag lost", interruptedAfterwards.get());
    }

    @Test
    public void singleAttemptSenderTriesOnceAndLeavesTheRetryToTheCaller()
    {
        EventMessageSender singleAttempt = EventMessageSender.singleAttempt(jmsOperations);
        doThrow(brokerDown()).doNothing().when(jmsOperations).send(eq(QUEUE), any(MessageCreator.class));

        AlfrescoRuntimeException failure = assertThrows(AlfrescoRuntimeException.class, () -> singleAttempt.send(MESSAGE));

        assertTrue(failure.getCause() instanceof UncategorizedJmsException);
        verify(jmsOperations, times(1)).send(eq(QUEUE), any(MessageCreator.class));
    }

    private static RetryTemplate quickRetries()
    {
        return new RetryTemplate(RetryPolicy.builder()
                .includes(JmsException.class)
                .maxRetries(Long.MAX_VALUE)
                .delay(Duration.ofMillis(10))
                .build());
    }

    private static UncategorizedJmsException brokerDown()
    {
        return new UncategorizedJmsException("Broker down in a test");
    }
}
