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

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import jakarta.jms.Destination;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import org.alfresco.messaging.EventMessageFactory;
import org.alfresco.messaging.EventMessageSender;
import org.alfresco.repo.transaction.AlfrescoTransactionSupport;
import org.alfresco.util.transaction.TransactionListenerAdapter;

/**
 * Sends events after the transaction commits. After commit the transaction's events go to {@link #sendCommitted(Runnable)} as one batch, where each is written as a message and sent. An event that cannot be written or sent is logged and does not stop the next one, and the transaction has committed.
 * 
 * @author Cristian Turlica
 */
public class TransactionAwareEventProducer extends AbstractEventProducer
{
    private static Log logger = LogFactory.getLog(TransactionAwareEventProducer.class);

    static final String POST_TRANSACTION_PENDING_REQUESTS = "postTransactionPendingEventRequests";

    private final EventMessageFactory messageFactory;
    private final EventMessageSender sender;

    public TransactionAwareEventProducer(EventMessageFactory messageFactory, EventMessageSender sender)
    {
        super();
        this.messageFactory = Objects.requireNonNull(messageFactory, "messageFactory");
        this.sender = Objects.requireNonNull(sender, "sender");
    }

    @Override
    public void send(Destination destination, Object event, Map<String, Object> headers)
    {
        var pendingEvent = new PendingEvent(destination, event, headers);
        String currentTxn = AlfrescoTransactionSupport.getTransactionId();
        TransactionListener transactionListener = new TransactionListener("TxEvPr" + currentTxn);

        AlfrescoTransactionSupport.bindListener(transactionListener);
        List<PendingEvent> pendingEvents = AlfrescoTransactionSupport.getResource(POST_TRANSACTION_PENDING_REQUESTS);

        if (pendingEvents == null)
        {
            pendingEvents = new LinkedList<>();
            AlfrescoTransactionSupport.bindResource(POST_TRANSACTION_PENDING_REQUESTS, pendingEvents);
        }

        pendingEvents.add(pendingEvent);
    }

    /**
     * Sends the events of a committed transaction. Called in afterCommit, where the transaction still holds its DB connection; sends at once.
     */
    protected void sendCommitted(Runnable sends)
    {
        sends.run();
    }

    private void sendAll(List<PendingEvent> pendingEvents, String listenerId)
    {
        for (var pendingEvent : pendingEvents)
        {
            try
            {
                var eventMessage = messageFactory.create(pendingEvent.destination(), pendingEvent.event(), pendingEvent.headers());
                sender.send(eventMessage);
            }
            catch (Exception e)
            {
                logger.error("Could not send an event to " + pendingEvent.destination() + " after commit (" + listenerId + "): " + e.getMessage(), e);
            }
        }
    }

    /**
     * An event waiting for its transaction to commit. The headers are copied when it is queued, so the caller's map can change afterwards.
     */
    record PendingEvent(Destination destination, Object event, Map<String, Object> headers)
    {
        PendingEvent
        {
            headers = headers == null ? Map.of() : Collections.unmodifiableMap(new HashMap<>(headers));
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
            List<PendingEvent> pendingEvents = List.copyOf(AlfrescoTransactionSupport.getResource(POST_TRANSACTION_PENDING_REQUESTS));
            sendCommitted(() -> sendAll(pendingEvents, id));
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
