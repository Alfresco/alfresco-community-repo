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

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.broker.BrokerPluginSupport;
import org.apache.activemq.broker.ConnectionContext;
import org.apache.activemq.broker.ProducerBrokerExchange;
import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.TransactionId;
import org.junit.After;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.core.env.MapPropertySource;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.repo.event2.Event2MessageProducer;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.repo.rendition2.RenditionService2Impl;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.util.GUID;
import org.alfresco.util.testing.category.NeverRunsTests;

/**
 * Sending when the broker fails a commit, and receiving after the broker was down at startup, using the Messaging subsystem context and an embedded broker.
 */
@Category(NeverRunsTests.class)
public class MessagingFaultsTest
{
    private static final long TIMEOUT_MS = 30_000;
    private static final long OUTAGE_MS = 2_000;

    private final EmbeddedBroker broker = new EmbeddedBroker();
    private final String failoverUrl = broker.failoverUrl();
    private final String plainUrl = broker.url();
    private final String event2Queue = "messaging-faults-test." + GUID.generate() + ".event2";
    private GenericXmlApplicationContext context;

    @After
    public void tearDown() throws Exception
    {
        if (context != null)
        {
            context.close();
        }
        broker.close();
    }

    /** The Enterprise outbox deletes an event once its send returns, outside any transaction, so a send whose commit fails must throw. */
    @Test(timeout = TIMEOUT_MS)
    public void sendWhoseCommitTheBrokerRejectsFails() throws Exception
    {
        var failFirstCommit = new FailFirstCommit(event2Queue);
        broker.start(failFirstCommit);
        context = context(failoverUrl);
        Event2MessageProducer producer = context.getBean(Event2MessageProducer.class);

        assertThrows(AlfrescoRuntimeException.class, () -> producer.send("event2 event"));

        assertTrue("The broker did not reject a commit", failFirstCommit.failed());
        try (JmsTestClient client = new JmsTestClient(new ActiveMQConnectionFactory(plainUrl)))
        {
            assertNull("Delivered although the send failed", client.receive(new ActiveMQQueue(event2Queue), OUTAGE_MS));
        }
    }

    @Test(timeout = 2 * TIMEOUT_MS)
    public void consumersStartWhileTheBrokerIsDownAndConsumeOnceItIsBack() throws Exception
    {
        long started = System.currentTimeMillis();
        context = context(failoverUrl);
        assertTrue("Start waited for the broker", System.currentTimeMillis() - started < OUTAGE_MS);

        broker.start();
        NodeRef nodeRef = new NodeRef("workspace://SpacesStore/" + GUID.generate());
        OnContentUpdatePolicyEvent event = new OnContentUpdatePolicyEvent();
        event.setNodeRef(nodeRef.toString());
        event.setNewContent(true);
        try (JmsTestClient client = new JmsTestClient(new ActiveMQConnectionFactory(plainUrl)))
        {
            client.sendText(new ActiveMQQueue("acs-repo-rendition-events-test"), context.getBean("alfrescoEventObjectMapper", ObjectMapper.class)
                    .writeValueAsString(event), GUID.generate());
        }

        verify(context.getBean(RenditionService2Impl.class), timeout(TIMEOUT_MS)).onContentUpdate(nodeRef, true);
    }

    private GenericXmlApplicationContext context(String brokerUrl)
    {
        Map<String, Object> faults = Map.of(
                "messaging.broker.url", brokerUrl,
                "messaging.broker.username", "",
                "messaging.broker.password", "",
                "repo.event2.topic.endpoint", "jms:queue:" + event2Queue);
        GenericXmlApplicationContext context = new GenericXmlApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("faults", faults));
        context.load("classpath:messaging-broker-test-context.xml");
        context.refresh();
        return context;
    }

    /** Rejects the first commit of a transaction that sends to the queue. */
    private static class FailFirstCommit extends BrokerPluginSupport
    {
        private final String queue;
        private final Set<TransactionId> transactions = ConcurrentHashMap.newKeySet();
        private final AtomicBoolean failed = new AtomicBoolean();

        FailFirstCommit(String queue)
        {
            super();
            this.queue = queue;
        }

        @Override
        public void send(ProducerBrokerExchange producerExchange, org.apache.activemq.command.Message message) throws Exception
        {
            if (message.getTransactionId() != null && queue.equals(message.getDestination().getPhysicalName()))
            {
                transactions.add(message.getTransactionId());
            }
            super.send(producerExchange, message);
        }

        boolean failed()
        {
            return failed.get();
        }

        @Override
        public void commitTransaction(ConnectionContext context, TransactionId xid, boolean onePhase) throws Exception
        {
            if (transactions.contains(xid) && failed.compareAndSet(false, true))
            {
                throw new IOException("Commit failed by the test");
            }
            super.commitTransaction(context, xid, onePhase);
        }
    }
}
