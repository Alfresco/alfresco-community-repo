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
package org.alfresco.repo.rawevents;

import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executor;
import jakarta.jms.Destination;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import org.alfresco.messaging.EventMessage;
import org.alfresco.messaging.EventMessageFactory;
import org.alfresco.messaging.EventMessageSender;
import org.alfresco.repo.transaction.AlfrescoTransactionSupport;
import org.alfresco.util.transaction.TransactionListenerAdapter;

/**
 * Sends events after the transaction commits. An event becomes a message when it is sent, inside the transaction, so an event that cannot be written fails the transaction. After commit the transaction's messages go to the executor as one batch; a message that is not sent is logged and does not stop the next one.
 * 
 * @author Cristian Turlica
 */
public class TransactionAwareEventProducer extends AbstractEventProducer
{
    private static Log logger = LogFactory.getLog(TransactionAwareEventProducer.class);

    static final String POST_TRANSACTION_PENDING_REQUESTS = "postTransactionPendingEventRequests";

    private final EventMessageFactory messageFactory;
    private final EventMessageSender sender;
    private final Executor committedSendExecutor;

    /**
     * @param committedSendExecutor
     *            runs the sends of each committed transaction. It is called in afterCommit, where the transaction still holds its DB connection.
     */
    public TransactionAwareEventProducer(EventMessageFactory messageFactory, EventMessageSender sender, Executor committedSendExecutor)
    {
        super();
        this.messageFactory = Objects.requireNonNull(messageFactory, "messageFactory");
        this.sender = Objects.requireNonNull(sender, "sender");
        this.committedSendExecutor = Objects.requireNonNull(committedSendExecutor, "committedSendExecutor");
    }

    @Override
    public void send(String endpointUri, Object event, Map<String, Object> headers)
    {
        var eventMessage = messageFactory.create(endpointUri, event, headers);
        queue(eventMessage);
    }

    @Override
    public void send(Destination destination, Object event, Map<String, Object> headers)
    {
        var eventMessage = messageFactory.create(destination, event, headers);
        queue(eventMessage);
    }

    private void queue(EventMessage message)
    {
        String currentTxn = AlfrescoTransactionSupport.getTransactionId();
        TransactionListener transactionListener = new TransactionListener("TxEvPr" + currentTxn);

        AlfrescoTransactionSupport.bindListener(transactionListener);
        List<EventMessage> eventMessages = AlfrescoTransactionSupport.getResource(POST_TRANSACTION_PENDING_REQUESTS);

        if (eventMessages == null)
        {
            eventMessages = new LinkedList<>();
            AlfrescoTransactionSupport.bindResource(POST_TRANSACTION_PENDING_REQUESTS, eventMessages);
        }

        eventMessages.add(message);
    }

    private void sendAll(List<EventMessage> eventMessages, String listenerId)
    {
        for (var eventMessage : eventMessages)
        {
            try
            {
                sender.send(eventMessage);
            }
            catch (Exception e)
            {
                logger.error("Could not send " + eventMessage + " after commit (" + listenerId + "): " + e.getMessage(), e);
            }
        }
    }

    private class TransactionListener extends TransactionListenerAdapter implements org.alfresco.repo.transaction.TransactionListener
    {
        private final String id;

        TransactionListener(String uniqueId)
        {
            this.id = uniqueId;

            if (logger.isDebugEnabled())
            {
                logger.debug("Created lister with id = " + id);
            }
        }

        @Override
        public void afterCommit()
        {
            List<EventMessage> eventMessages = List.copyOf(AlfrescoTransactionSupport.getResource(POST_TRANSACTION_PENDING_REQUESTS));
            committedSendExecutor.execute(() -> sendAll(eventMessages, id));
        }

        @Override
        public void flush()
        {}

        @Override
        public boolean equals(Object o)
        {
            if (this == o)
            {
                return true;
            }
            if (!(o instanceof TransactionAwareEventProducer.TransactionListener))
            {
                return false;
            }
            TransactionAwareEventProducer.TransactionListener that = (TransactionAwareEventProducer.TransactionListener) o;
            return Objects.equals(id, that.id);
        }

        @Override
        public int hashCode()
        {
            return Objects.hash(id);
        }
    }
}
