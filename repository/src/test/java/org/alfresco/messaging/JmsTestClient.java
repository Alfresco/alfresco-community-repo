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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.jms.BytesMessage;
import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.DeliveryMode;
import jakarta.jms.Destination;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.MessageProducer;
import jakarta.jms.ObjectMessage;
import jakarta.jms.Queue;
import jakarta.jms.QueueBrowser;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;

import org.apache.activemq.command.ActiveMQDestination;
import org.apache.activemq.command.ActiveMQQueue;
import org.springframework.context.ApplicationContext;

import org.alfresco.repo.management.subsystems.ChildApplicationContextFactory;

/**
 * Plain JMS client for the messaging tests, so that what the tests send and read does not depend on the code under test.
 */
public final class JmsTestClient implements AutoCloseable
{
    public static final Queue DEAD_LETTER_QUEUE = new ActiveMQQueue("ActiveMQ.DLQ");
    public static final String TEST_ID = "testId";

    private final Connection connection;
    private final Session session;

    public JmsTestClient(ConnectionFactory connectionFactory) throws JMSException
    {
        connection = connectionFactory.createConnection();
        connection.start();
        session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
    }

    /**
     * Connects to the broker the repository uses, with the connection factory of its Messaging subsystem.
     */
    public static JmsTestClient connectToRepositoryBroker(ApplicationContext repositoryContext) throws JMSException
    {
        return new JmsTestClient(repositoryConnectionFactory(repositoryContext));
    }

    public static ConnectionFactory repositoryConnectionFactory(ApplicationContext repositoryContext)
    {
        ApplicationContext messaging = repositoryContext.getBean("Messaging", ChildApplicationContextFactory.class).getApplicationContext();
        return messaging.getBean("activeMqConnectionFactory", ConnectionFactory.class);
    }

    MessageConsumer subscribe(Destination destination) throws JMSException
    {
        return session.createConsumer(destination);
    }

    public Message receive(Destination destination, long timeoutMs) throws JMSException
    {
        try (MessageConsumer consumer = session.createConsumer(destination))
        {
            return consumer.receive(timeoutMs);
        }
    }

    public Message receive(Destination destination, String testId, long timeoutMs) throws JMSException
    {
        try (MessageConsumer consumer = session.createConsumer(destination, TEST_ID + " = '" + testId + "'"))
        {
            return consumer.receive(timeoutMs);
        }
    }

    /** Receives until no message arrives within {@code quietMs}. */
    public List<Message> receiveAll(Destination destination, long timeoutMs, long quietMs) throws JMSException
    {
        List<Message> messages = new ArrayList<>();
        try (MessageConsumer consumer = session.createConsumer(destination))
        {
            for (Message message = consumer.receive(timeoutMs); message != null; message = consumer.receive(quietMs))
            {
                messages.add(message);
            }
        }
        return messages;
    }

    boolean contains(Queue queue, String testId) throws JMSException
    {
        try (QueueBrowser browser = session.createBrowser(queue, TEST_ID + " = '" + testId + "'"))
        {
            return browser.getEnumeration().hasMoreElements();
        }
    }

    public void sendText(Destination destination, String body, String testId) throws JMSException
    {
        TextMessage message = session.createTextMessage(body);
        message.setStringProperty(TEST_ID, testId);
        send(destination, message);
    }

    public void sendBytes(Destination destination, byte[] body, String testId) throws JMSException
    {
        BytesMessage message = session.createBytesMessage();
        message.writeBytes(body);
        message.setStringProperty(TEST_ID, testId);
        send(destination, message);
    }

    public void sendObject(Destination destination, Serializable body, String testId) throws JMSException
    {
        ObjectMessage message = session.createObjectMessage(body);
        message.setStringProperty(TEST_ID, testId);
        send(destination, message);
    }

    private void send(Destination destination, Message message) throws JMSException
    {
        try (MessageProducer producer = session.createProducer(destination))
        {
            producer.setDeliveryMode(DeliveryMode.PERSISTENT);
            producer.send(message);
        }
    }

    @Override
    public void close() throws JMSException
    {
        connection.close();
    }

    /** What a consumer of a message sent by the repository can see. */
    record ReceivedMessage(String destination, String type, String body, String correlationId, String replyTo, int deliveryMode,
            int priority, long expiration, String jmsType, Map<String, Object> properties)
    {

        static final String TEXT = "TextMessage";

        static ReceivedMessage of(Message message) throws JMSException
        {
            if (message == null)
            {
                return null;
            }
            String type = message instanceof TextMessage ? TEXT : message.getClass().getSimpleName();
            String body = message instanceof TextMessage text ? text.getText() : null;
            return new ReceivedMessage(name(message.getJMSDestination()), type, body, message.getJMSCorrelationID(),
                    name(message.getJMSReplyTo()), message.getJMSDeliveryMode(), message.getJMSPriority(), message.getJMSExpiration(),
                    message.getJMSType(), properties(message));
        }

        private static String name(Destination destination)
        {
            return destination == null ? null : ((ActiveMQDestination) destination).getQualifiedName();
        }

        private static Map<String, Object> properties(Message message) throws JMSException
        {
            Map<String, Object> properties = new HashMap<>();
            for (Enumeration<?> names = message.getPropertyNames(); names.hasMoreElements();)
            {
                String name = (String) names.nextElement();
                properties.put(name, message.getObjectProperty(name));
            }
            return Collections.unmodifiableMap(properties);
        }
    }
}
