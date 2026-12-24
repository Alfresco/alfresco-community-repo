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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTopic;
import org.apache.logging.log4j.Level;
import org.junit.Test;

import org.alfresco.util.log4j.Log4jAppenderUtil;

public class JmsDestinationsTest
{
    @Test
    public void endpointsResolveToTheirDestination()
    {
        assertEquals(new ActiveMQTopic("alfresco.repo.event2"), JmsDestinations.resolve("amqp:topic:alfresco.repo.event2"));
        assertEquals(new ActiveMQTopic("VirtualTopic.alfresco.repo.event2"), JmsDestinations.resolve("amqp:topic:VirtualTopic.alfresco.repo.event2"));
        assertEquals(new ActiveMQTopic("t"), JmsDestinations.resolve("jms:topic:t"));
        assertEquals(new ActiveMQTopic("t"), JmsDestinations.resolve("activemq:topic:t"));
        assertEquals(new ActiveMQQueue("acs-repo-rendition-events"), JmsDestinations.resolve("jms:acs-repo-rendition-events?jmsMessageType=Text"));
        assertEquals(new ActiveMQQueue("org.alfresco.transform.t-request.acs"),
                JmsDestinations.resolve("jms:org.alfresco.transform.t-request.acs?jmsMessageType=Text&preserveMessageQos=true"));
        assertEquals(new ActiveMQQueue("q"), JmsDestinations.resolve("jms:queue:q"));
        assertEquals(new ActiveMQQueue("q"), JmsDestinations.resolve("activemq:q"));
        assertEquals(new ActiveMQQueue("q"), JmsDestinations.resolve("amqp:queue:q"));
        assertEquals(new ActiveMQQueue("q"), JmsDestinations.resolve("q"));
        assertEquals(new ActiveMQQueue("q"), JmsDestinations.resolve(" jms:q "));
        assertEquals(new ActiveMQQueue("a,b"), JmsDestinations.resolve("jms:a,b"));
        assertEquals(new ActiveMQQueue("q"), JmsDestinations.resolve("jms:q?jmsMessageType=Text&concurrentConsumers=2&maxConcurrentConsumers=5"));
    }

    @Test
    public void slashesAfterAPrefixAreIgnoredAsInCamel()
    {
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("jms://my-queue"));
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("jms:queue://my-queue"));
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("jms:queue:/my-queue"));
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("jms://queue:my-queue"));
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("jms://queue://my-queue"));
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("jms://my-queue?jmsMessageType=Text"));
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("activemq://my-queue"));
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("amqp:queue://my-queue"));
        assertEquals(new ActiveMQQueue("my-queue"), JmsDestinations.resolve("queue://my-queue"));
        assertEquals(new ActiveMQTopic("my-topic"), JmsDestinations.resolve("jms:topic://my-topic"));
        assertEquals(new ActiveMQTopic("my-topic"), JmsDestinations.resolve("amqp:topic://my-topic"));
        assertEquals(new ActiveMQTopic("my-topic"), JmsDestinations.resolve("activemq://topic:my-topic"));
        assertEquals(new ActiveMQTopic("my-topic"), JmsDestinations.resolve("topic://my-topic"));
        assertEquals("2-2", JmsDestinations.concurrency("jms://my-queue?concurrentConsumers=2"));
    }

    /** In the listener container's "lower-upper" form: Camel's concurrentConsumers, default 1, up to maxConcurrentConsumers. */
    @Test
    public void concurrencyComesFromTheEndpointAsInCamel()
    {
        assertEquals("1-1", JmsDestinations.concurrency("jms:q?jmsMessageType=Text"));
        assertEquals("3-3", JmsDestinations.concurrency("jms:q?concurrentConsumers=3"));
        assertEquals("2-5", JmsDestinations.concurrency("jms:q?concurrentConsumers=2&maxConcurrentConsumers=5"));
        assertEquals("1-4", JmsDestinations.concurrency("jms:q?maxConcurrentConsumers=4"));
        assertEquals("2-2", JmsDestinations.concurrency("jms:q?concurrentConsumers=2&maxConcurrentConsumers=2"));
    }

    @Test
    public void invalidConsumerCountsAreRejected()
    {
        for (String endpoint : new String[]{"jms:q?concurrentConsumers=0", "jms:q?concurrentConsumers=-1", "jms:q?concurrentConsumers=two",
                "jms:q?concurrentConsumers=", "jms:q?concurrentConsumers", "jms:q?concurrentConsumers=null", "jms:q?maxConcurrentConsumers=0", "jms:q?concurrentConsumers=3&maxConcurrentConsumers=2",
                "jms:q?concurrentConsumers=2&concurrentConsumers=3"})
        {
            assertThrows(endpoint, IllegalArgumentException.class, () -> JmsDestinations.resolve(endpoint));
            assertThrows(endpoint, IllegalArgumentException.class, () -> JmsDestinations.concurrency(endpoint));
        }
    }

    @Test
    public void unsupportedEndpointsAreRejected()
    {
        for (String endpoint : new String[]{null, "", "jms:", "jms://", "jms:queue:", "jms:queue://", "mock:q", "direct:alfresco.raw.events", "//q", "jms:/q", "jms:///q",
                "jms:topic:queue:q"})
        {
            assertThrows(endpoint, IllegalArgumentException.class, () -> JmsDestinations.resolve(endpoint));
        }
    }

    @Test
    public void oneErrorNamesEveryWrongConsumerCountAndWhy()
    {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> JmsDestinations.concurrency("jms:q?timeToLive=5000&concurrentConsumers=3&concurrentConsumers=4&maxConcurrentConsumers=two&maxConcurrentConsumers=2"));

        for (String problem : new String[]{"'concurrentConsumers=4' sets concurrentConsumers more than once", "'maxConcurrentConsumers=two' must be a positive number",
                "'maxConcurrentConsumers=2' must not be lower than concurrentConsumers"})
        {
            assertTrue(error.getMessage(), error.getMessage().contains(problem));
        }
        assertFalse(error.getMessage(), error.getMessage().contains("timeToLive"));
    }

    /** Camel's options other than the consumer counts, unknown names and empty ones are not checked. Values are not logged: Camel's password is an option. */
    @Test
    public void optionsTheRepositoryDoesNotUseAreIgnoredWithAWarning()
    {
        String endpoint = "jms:q?jmsMessageType=Bytes&preserveMessageQos=false&password=secret&concurrentConsumer=5&&concurrentConsumers=2&jmsMessageType=Text&";

        List<String> warnings = Log4jAppenderUtil.messagesLoggedWhile(JmsDestinations.class, Level.WARN, () -> {
            assertEquals(new ActiveMQQueue("q"), JmsDestinations.resolve(endpoint));
            assertEquals("2-2", JmsDestinations.concurrency(endpoint));
            assertEquals(new ActiveMQQueue("q"), JmsDestinations.resolve("jms:q?"));
        });

        assertEquals(List.of("Messaging endpoint 'jms:q': ignoring options the repository does not use: 'jmsMessageType', 'preserveMessageQos', 'password', 'concurrentConsumer'"), warnings);
    }

    @Test
    public void errorsLeaveOutOptionsThatSpanLines()
    {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> JmsDestinations.resolve("jms:q?password=first-line\nsecond-line"));

        assertTrue(error.getMessage(), error.getMessage().startsWith("Unsupported messaging endpoint 'jms:q':"));
        assertFalse(error.getMessage(), error.getMessage().contains("second-line"));
    }

    @Test
    public void replyQueueMustBeASingleQueueWithoutOptions()
    {
        assertEquals(new ActiveMQQueue("reply"), JmsDestinations.resolveReplyQueue("reply"));
        assertEquals(new ActiveMQQueue("reply"), JmsDestinations.resolveReplyQueue("jms:reply"));
        assertEquals(new ActiveMQQueue("reply"), JmsDestinations.resolveReplyQueue("activemq:queue:reply"));
        assertEquals(new ActiveMQQueue("reply"), JmsDestinations.resolveReplyQueue("queue://reply"));
        assertEquals(new ActiveMQQueue("reply"), JmsDestinations.resolveReplyQueue("jms://reply"));
        assertEquals(new ActiveMQQueue("reply"), JmsDestinations.resolveReplyQueue("jms:queue://reply"));

        for (String replyQueue : new String[]{null, "", "jms:topic:reply", "jms:topic://reply", "topic://reply", "reply?jmsMessageType=Text", "reply?concurrentConsumers=2", "reply,topic://alfresco.repo.event2",
                "jms:queue:a,b", "queue://a,topic://b", "queue://", "mock:reply"})
        {
            assertThrows(replyQueue, IllegalArgumentException.class, () -> JmsDestinations.resolveReplyQueue(replyQueue));
        }
    }
}
