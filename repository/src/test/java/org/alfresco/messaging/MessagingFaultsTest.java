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

import static org.awaitility.Awaitility.await;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.broker.BrokerFilter;
import org.apache.activemq.broker.BrokerPluginSupport;
import org.apache.activemq.broker.ConnectionContext;
import org.apache.activemq.broker.ProducerBrokerExchange;
import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ConnectionInfo;
import org.apache.activemq.command.TransactionId;
import org.apache.activemq.transport.failover.FailoverTransport;
import org.junit.After;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.repo.event2.Event2MessageProducer;
import org.alfresco.repo.rawevents.TransactionAwareEventProducer;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.repo.rendition2.RenditionService2Impl;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.util.GUID;
import org.alfresco.util.testing.category.NeverRunsTests;

/**
 * Sending and receiving while the broker is down, restarts or fails a commit, using the Messaging subsystem context and an embedded broker.
 */
@Category(NeverRunsTests.class)
public class MessagingFaultsTest
{
    private static final long TIMEOUT_MS = 30_000;
    private static final long OUTAGE_MS = 2_000;

    private final EmbeddedBroker broker = new EmbeddedBroker();
    private final String failoverUrl = broker.failoverUrl();
    private final String plainUrl = broker.url();
    private final String queue = "messaging-faults-test." + GUID.generate();
    private final String event2Queue = queue + ".event2";
    private final ExecutorService senders = Executors.newCachedThreadPool();
    private final List<GenericXmlApplicationContext> contexts = new ArrayList<>();
    private volatile Thread sender;

    @After
    public void tearDown() throws Exception
    {
        contexts.forEach(GenericXmlApplicationContext::close);
        senders.shutdownNow();
        broker.close();
    }

    @Test
    public void rawEventSentWhileTheBrokerIsDownIsDeliveredOnceItIsBack() throws Exception
    {
        GenericXmlApplicationContext context = context(plainUrl);
        Future<?> send = sendInBackground(() -> inTransaction(context, () -> rawEventProducer(context).send("jms:" + queue, "raw event")));

        awaitSendIn(SendRetryTemplate.class, "waitToRetry");
        broker.start();

        send.get(TIMEOUT_MS, MILLISECONDS);
        assertEquals("raw event", receiveText(queue));
    }

    @Test
    public void event2EventSentWhileTheBrokerIsDownIsDeliveredOnceItIsBack() throws Exception
    {
        GenericXmlApplicationContext context = context(plainUrl);
        Future<?> send = sendInBackground(() -> event2Producer(context).send("event2 event"));

        awaitSendIn(SendRetryTemplate.class, "waitToRetry");
        broker.start();

        send.get(TIMEOUT_MS, MILLISECONDS);
        assertEquals("event2 event", receiveText(event2Queue));
    }

    @Test(timeout = TIMEOUT_MS)
    public void rawEventWhoseCommitTheBrokerRejectsIsResent() throws Exception
    {
        var failFirstCommit = new FailFirstCommit(queue, false);
        broker.start(failFirstCommit);
        GenericXmlApplicationContext context = context(failoverUrl);

        inTransaction(context, () -> rawEventProducer(context).send("jms:" + queue, "raw event"));

        assertTrue("The broker did not reject a commit", failFirstCommit.failed());
        assertEquals("raw event", receiveText(queue));
    }

    /** The loss MNT-25976 measured: the failover transport reconnects, then rolls back the transaction whose commit was in flight. */
    @Test(timeout = TIMEOUT_MS)
    public void rawEventWhoseCommitIsCutOffIsResent() throws Exception
    {
        var failFirstCommit = new FailFirstCommit(queue, true);
        broker.start(failFirstCommit);
        GenericXmlApplicationContext context = context(failoverUrl);

        inTransaction(context, () -> rawEventProducer(context).send("jms:" + queue, "raw event"));

        assertTrue("The broker did not cut off a commit", failFirstCommit.failed());
        assertEquals("raw event", receiveText(queue));
    }

    /** The Enterprise outbox deletes an event once its send returns, outside any transaction, so a send whose commit fails must throw. */
    @Test(timeout = TIMEOUT_MS)
    public void singleAttemptSendWhoseCommitTheBrokerRejectsFails() throws Exception
    {
        var failFirstCommit = new FailFirstCommit(event2Queue, false);
        broker.start(failFirstCommit);
        GenericXmlApplicationContext context = context(failoverUrl);
        Event2MessageProducer singleAttempt = context.getBean("singleAttemptEvent2MessageProducer", Event2MessageProducer.class);

        assertThrows(AlfrescoRuntimeException.class, () -> singleAttempt.send("event2 event"));

        assertTrue("The broker did not reject a commit", failFirstCommit.failed());
        try (JmsTestClient client = new JmsTestClient(new ActiveMQConnectionFactory(plainUrl)))
        {
            assertNull("Delivered although the send failed", client.receive(new ActiveMQQueue(event2Queue), OUTAGE_MS));
        }
    }

    @Test
    public void senderRetryingDuringAnOutageStopsWhenTheContextCloses() throws Exception
    {
        GenericXmlApplicationContext context = context(plainUrl);
        Event2MessageProducer producer = event2Producer(context);
        Future<?> send = sendInBackground(() -> producer.send("event2 event"));
        awaitSendIn(SendRetryTemplate.class, "waitToRetry");

        context.close();

        ExecutionException failure = assertThrows(ExecutionException.class, () -> send.get(TIMEOUT_MS, MILLISECONDS));
        assertTrue(failure.getCause().getCause() instanceof EventSenderStoppedException);
    }

    @Test(timeout = TIMEOUT_MS)
    public void sendGivesUpAfterTheConfiguredRetriesWhileTheBrokerIsDown()
    {
        GenericXmlApplicationContext context = context(plainUrl, Map.of(
                "messaging.send.retry.maxRetries", "1",
                "messaging.send.retry.delay", "0"));

        assertThrows(AlfrescoRuntimeException.class, () -> event2Producer(context).send("event2 event"));
    }

    /** With the shipped failover URL an attempt waits inside ActiveMQ while the broker is down, as on master. */
    @Test
    public void sendWaitingForTheFailoverTransportEndsWhenTheContextCloses() throws Exception
    {
        GenericXmlApplicationContext context = context(failoverUrl);
        Event2MessageProducer producer = event2Producer(context);
        Future<?> send = sendInBackground(() -> producer.send("event2 event"));
        awaitSendIn(FailoverTransport.class, "oneway");

        senders.submit(context::close).get(TIMEOUT_MS, MILLISECONDS);

        ExecutionException failure = assertThrows(ExecutionException.class, () -> send.get(TIMEOUT_MS, MILLISECONDS));
        assertTrue(String.valueOf(failure.getCause().getCause()), failure.getCause().getCause() instanceof EventSenderStoppedException);
    }

    @Test(timeout = TIMEOUT_MS)
    public void sendGivesUpAfterTheConfiguredRetriesWhenTheBrokerRejectsTheConnection() throws Exception
    {
        broker.start(next -> new BrokerFilter(next) {
            @Override
            public void addConnection(ConnectionContext context, ConnectionInfo info)
            {
                throw new SecurityException("User name [" + info.getUserName() + "] or password is invalid.");
            }
        });
        GenericXmlApplicationContext context = context(failoverUrl, Map.of(
                "messaging.send.retry.maxRetries", "1",
                "messaging.send.retry.delay", "0"));

        assertThrows(AlfrescoRuntimeException.class, () -> event2Producer(context).send("event2 event"));
    }

    @Test(timeout = 2 * TIMEOUT_MS)
    public void consumersStartWhileTheBrokerIsDownAndConsumeOnceItIsBack() throws Exception
    {
        long started = System.currentTimeMillis();
        GenericXmlApplicationContext context = context(failoverUrl);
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
        return context(brokerUrl, Map.of());
    }

    private GenericXmlApplicationContext context(String brokerUrl, Map<String, Object> properties)
    {
        Map<String, Object> faults = new HashMap<>(properties);
        faults.put("messaging.broker.url", brokerUrl);
        faults.put("messaging.broker.username", "");
        faults.put("messaging.broker.password", "");
        faults.put("repo.event2.topic.endpoint", "jms:queue:" + event2Queue);
        GenericXmlApplicationContext context = new GenericXmlApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("faults", faults));
        context.load("classpath:messaging-broker-test-context.xml");
        context.refresh();
        contexts.add(context);
        return context;
    }

    private static TransactionAwareEventProducer rawEventProducer(GenericXmlApplicationContext context)
    {
        return context.getBean(TransactionAwareEventProducer.class);
    }

    private static Event2MessageProducer event2Producer(GenericXmlApplicationContext context)
    {
        return context.getBean(Event2MessageProducer.class);
    }

    private static void inTransaction(GenericXmlApplicationContext context, Runnable work)
    {
        context.getBean(TransactionTemplate.class).executeWithoutResult(status -> work.run());
    }

    private Future<?> sendInBackground(Runnable send)
    {
        return senders.submit(() -> {
            sender = Thread.currentThread();
            send.run();
        });
    }

    /** Waits until the background send is in the method, so the outage really reached it. */
    private void awaitSendIn(Class<?> type, String method)
    {
        await().atMost(TIMEOUT_MS, MILLISECONDS).until(() -> sender != null && Arrays.stream(sender.getStackTrace())
                .anyMatch(frame -> type.getName().equals(frame.getClassName()) && method.equals(frame.getMethodName())));
    }

    private String receiveText(String queueName) throws Exception
    {
        try (JmsTestClient client = new JmsTestClient(new ActiveMQConnectionFactory(plainUrl)))
        {
            Message message = client.receive(new ActiveMQQueue(queueName), TIMEOUT_MS);
            assertNotNull("Not delivered", message);
            return ((TextMessage) message).getText();
        }
    }

    /** Fails the first commit of a transaction that sends to the queue: rejected, or cut off by closing the client's connection. */
    private static class FailFirstCommit extends BrokerPluginSupport
    {
        private final String queue;
        private final boolean cutConnection;
        private final Set<TransactionId> transactions = ConcurrentHashMap.newKeySet();
        private final AtomicBoolean failed = new AtomicBoolean();

        FailFirstCommit(String queue, boolean cutConnection)
        {
            super();
            this.queue = queue;
            this.cutConnection = cutConnection;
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
                if (cutConnection)
                {
                    context.getConnection().serviceExceptionAsync(new IOException("Connection cut by the test"));
                    // A stopping connection drops the error response, so the client sees only the cut
                    await().atMost(TIMEOUT_MS, MILLISECONDS).untilTrue(context.getStopping());
                }
                throw new IOException("Commit failed by the test");
            }
            super.commitTransaction(context, xid, onePhase);
        }
    }
}
