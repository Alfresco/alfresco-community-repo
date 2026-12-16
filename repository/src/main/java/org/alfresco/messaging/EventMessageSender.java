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

import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.core.retry.Retryable;
import org.springframework.jms.core.JmsOperations;

import org.alfresco.error.AlfrescoRuntimeException;

/**
 * Sends {@link EventMessage}s to the broker. A send that fails with a JMS error is retried as {@link SendRetryTemplateFactory} describes, until the broker accepts the message, the configured retries run out, the sending thread is interrupted or the sender is stopped. The broker may then receive a message twice.
 * <p>
 * The repository stops the sender when it shuts down, because not every sending thread is interrupted then: the Event2 dequeue thread never is, so during a broker outage it would retry for ever.
 */
public class EventMessageSender
{
    private final JmsOperations jmsOperations;
    private final RetryTemplate retryTemplate;
    private volatile boolean stopped;

    /**
     * Creates a sender that makes one attempt per message, for callers that keep a message that was not sent and try again themselves, as the Enterprise Event2 outbox does.
     */
    public static EventMessageSender singleAttempt(JmsOperations jmsOperations)
    {
        return new EventMessageSender(jmsOperations, SendRetryTemplateFactory.createSingleAttempt());
    }

    /**
     * @param retryTemplate
     *            usually from {@link SendRetryTemplateFactory#create(long, long, long, double)}
     */
    public EventMessageSender(JmsOperations jmsOperations, RetryTemplate retryTemplate)
    {
        this.jmsOperations = jmsOperations;
        this.retryTemplate = retryTemplate;
    }

    /**
     * @throws AlfrescoRuntimeException
     *             if the message was not sent; the cause is the last failure, or an {@link EventSenderStoppedException}
     */
    // The RetryException holds every earlier failure as suppressed; as the cause it would log one stack trace per attempt
    @SuppressWarnings("PMD.PreserveStackTrace")
    public void send(EventMessage message)
    {
        try
        {
            retryTemplate.execute(new SendAttempt(message));
        }
        catch (RetryException e)
        {
            String interrupted = Thread.currentThread().isInterrupted() ? " (interrupted while waiting to retry)" : "";
            throw new AlfrescoRuntimeException("Could not send a message to " + message.getDestination() + interrupted, e.getCause());
        }
    }

    /**
     * Makes every later attempt fail with an {@link EventSenderStoppedException}: new sends, and the next attempt of sends that are waiting to retry.
     */
    public void stop()
    {
        stopped = true;
    }

    private final class SendAttempt implements Retryable<Void>
    {
        private final EventMessage message;

        private SendAttempt(EventMessage message)
        {
            this.message = message;
        }

        @Override
        public Void execute()
        {
            if (stopped)
            {
                throw new EventSenderStoppedException();
            }
            jmsOperations.send(message.getDestination(), message::toTextMessage);
            return null;
        }

        @Override
        public String getName()
        {
            return "send to " + message.getDestination();
        }
    }
}
