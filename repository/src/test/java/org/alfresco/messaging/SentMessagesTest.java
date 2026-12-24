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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import static org.alfresco.messaging.EventMessageFactory.AMQP_UNKNOWN;
import static org.alfresco.messaging.EventMessageFactory.JMS_AMQP_MESSAGE_FORMAT;
import static org.alfresco.messaging.JmsTestClient.ReceivedMessage.TEXT;

import java.util.HashMap;
import java.util.Map;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.DeliveryMode;
import jakarta.jms.Destination;
import jakarta.jms.MessageConsumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTopic;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.transaction.support.TransactionTemplate;

import org.alfresco.messaging.JmsTestClient.ReceivedMessage;
import org.alfresco.repo.event2.Event2MessageProducer;
import org.alfresco.repo.rawevents.TransactionAwareEventProducer;
import org.alfresco.repo.rawevents.types.EventType;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.util.GUID;
import org.alfresco.util.testing.category.NeverRunsTests;

/**
 * The messages the repository producers put on a running broker, as their consumers (ATS, Transform API clients, Event2 consumers) see them.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@Category(NeverRunsTests.class)
@ContextConfiguration(locations = "/messaging-broker-test-context.xml")
public class SentMessagesTest
{
    private static final long TIMEOUT_MS = 5000;
    private static final int DEFAULT_PRIORITY = 4;
    private static final Map<String, Object> PROPERTIES = Map.of(JMS_AMQP_MESSAGE_FORMAT, AMQP_UNKNOWN);

    @Autowired
    private TransactionAwareEventProducer transactionAwareEventProducer;
    @Autowired
    private Event2MessageProducer event2MessageProducer;
    @Autowired
    @Qualifier("alfrescoEventObjectMapper") private ObjectMapper eventObjectMapper;
    @Autowired
    @Qualifier("event2ObjectMapper") private ObjectMapper event2ObjectMapper;
    @Autowired
    @Qualifier("activeMqConnectionFactory") private ConnectionFactory connectionFactory;
    @Autowired
    private TransactionTemplate transactionTemplate;

    private JmsTestClient client;

    @Before
    public void setUp() throws Exception
    {
        client = new JmsTestClient(connectionFactory);
    }

    @After
    public void tearDown() throws Exception
    {
        client.close();
    }

    @Test
    public void event2EventIsPersistentJsonTextOnTheTopic() throws Exception
    {
        Map<String, String> event = Map.of("id", GUID.generate());

        try (MessageConsumer subscriber = client.subscribe(new ActiveMQTopic("alfresco.repo.event2.test")))
        {
            event2MessageProducer.send(event);

            assertEquals(new ReceivedMessage("topic://alfresco.repo.event2.test", TEXT, event2ObjectMapper.writeValueAsString(event), null, null,
                    DeliveryMode.PERSISTENT, DEFAULT_PRIORITY, 0, null, PROPERTIES), ReceivedMessage.of(subscriber.receive(TIMEOUT_MS)));
        }
    }

    @Test
    public void rawEventIsSentAsJsonTextAfterCommit() throws Exception
    {
        String queue = uniqueName();
        OnContentUpdatePolicyEvent event = new OnContentUpdatePolicyEvent();
        event.setId(GUID.generate());
        event.setType(EventType.CONTENT_UPDATED.toString());
        event.setNodeRef("workspace://SpacesStore/" + GUID.generate());

        transactionTemplate.executeWithoutResult(status -> {
            transactionAwareEventProducer.send(new ActiveMQQueue(queue), event);
            assertNull("Sent before commit", receive(new ActiveMQQueue(queue), 500));
        });

        assertEquals(new ReceivedMessage("queue://" + queue, TEXT, eventObjectMapper.writeValueAsString(event), null, null,
                DeliveryMode.PERSISTENT, DEFAULT_PRIORITY, 0, null, PROPERTIES), receive(new ActiveMQQueue(queue), TIMEOUT_MS));
    }

    @Test
    public void stringEventIsSentUnchanged() throws Exception
    {
        String queue = uniqueName();

        transactionTemplate.executeWithoutResult(status -> transactionAwareEventProducer.send(new ActiveMQQueue(queue), "plain text"));

        assertEquals(new ReceivedMessage("queue://" + queue, TEXT, "plain text", null, null, DeliveryMode.PERSISTENT, DEFAULT_PRIORITY, 0,
                null, PROPERTIES), receive(new ActiveMQQueue(queue), TIMEOUT_MS));
    }

    /** The shape of the Enterprise transform request. */
    @Test
    public void replyToHeaderBecomesJmsReplyTo() throws Exception
    {
        String queue = uniqueName();
        Map<String, String> request = Map.of("requestId", GUID.generate());

        transactionTemplate.executeWithoutResult(status -> transactionAwareEventProducer.send(JmsDestinations.resolve("jms:" + queue + "?jmsMessageType=Text&preserveMessageQos=true"),
                request, new HashMap<>(Map.of("JMSReplyTo", new ActiveMQQueue("reply-" + queue)))));

        assertEquals(new ReceivedMessage("queue://" + queue, TEXT, eventObjectMapper.writeValueAsString(request), null, "queue://reply-" + queue,
                DeliveryMode.PERSISTENT, DEFAULT_PRIORITY, 0, null, PROPERTIES), receive(new ActiveMQQueue(queue), TIMEOUT_MS));
    }

    /** The shape of the Enterprise transform reply. */
    @Test
    public void correlationIdHeaderBecomesJmsCorrelationId() throws Exception
    {
        String queue = uniqueName();
        Map<String, String> reply = Map.of("requestId", "request-1");

        transactionTemplate.executeWithoutResult(status -> transactionAwareEventProducer.send(new ActiveMQQueue(queue), reply,
                new HashMap<>(Map.of("JMSCorrelationID", "request-1"))));

        assertEquals(new ReceivedMessage("queue://" + queue, TEXT, eventObjectMapper.writeValueAsString(reply), "request-1", null,
                DeliveryMode.PERSISTENT, DEFAULT_PRIORITY, 0, null, PROPERTIES), receive(new ActiveMQQueue(queue), TIMEOUT_MS));
    }

    /** A header value that no JMS property can hold fails the same way on every attempt, so it is not retried. */
    @Test(timeout = 30_000)
    public void eventThatCannotBecomeAMessageDoesNotHoldUpTheNextOne() throws Exception
    {
        String queue = uniqueName();

        transactionTemplate.executeWithoutResult(status -> {
            transactionAwareEventProducer.send(new ActiveMQQueue(queue), "unsendable", new HashMap<>(Map.of("unsupportedType", new Object())));
            transactionAwareEventProducer.send(new ActiveMQQueue(queue), "next");
        });

        assertEquals(new ReceivedMessage("queue://" + queue, TEXT, "next", null, null, DeliveryMode.PERSISTENT, DEFAULT_PRIORITY, 0, null,
                PROPERTIES), receive(new ActiveMQQueue(queue), TIMEOUT_MS));
    }

    @Test
    public void everyEndpointFormReachesItsDestination() throws Exception
    {
        String name = uniqueName();
        Map<String, Destination> endpoints = Map.of(
                "jms:" + name, new ActiveMQQueue(name),
                "jms:queue:" + name, new ActiveMQQueue(name),
                "activemq:" + name, new ActiveMQQueue(name),
                "activemq:queue:" + name, new ActiveMQQueue(name),
                "amqp:" + name, new ActiveMQQueue(name),
                "amqp:queue:" + name, new ActiveMQQueue(name),
                "jms:topic:" + name, new ActiveMQTopic(name),
                "activemq:topic:" + name, new ActiveMQTopic(name),
                "amqp:topic:" + name, new ActiveMQTopic(name));

        for (Map.Entry<String, Destination> endpoint : endpoints.entrySet())
        {
            try (MessageConsumer consumer = client.subscribe(endpoint.getValue()))
            {
                transactionTemplate.executeWithoutResult(status -> transactionAwareEventProducer.send(JmsDestinations.resolve(endpoint.getKey()), endpoint.getKey()));

                ReceivedMessage received = ReceivedMessage.of(consumer.receive(TIMEOUT_MS));
                assertEquals(endpoint.getKey(), endpoint.getKey(), received == null ? null : received.body());
            }
        }
    }

    private ReceivedMessage receive(Destination destination, long timeoutMs)
    {
        try
        {
            return ReceivedMessage.of(client.receive(destination, timeoutMs));
        }
        catch (Exception e)
        {
            throw new IllegalStateException(e);
        }
    }

    private static String uniqueName()
    {
        return "sent-messages-test." + GUID.generate();
    }
}
