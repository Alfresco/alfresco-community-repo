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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import org.junit.After;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.springframework.context.support.GenericXmlApplicationContext;

import org.alfresco.repo.management.subsystems.ChildApplicationContextFactory;
import org.alfresco.util.testing.category.NeverRunsTests;

/**
 * Options on the endpoint properties, with the messaging beans wired as in production: the consumer counts Camel accepted are applied, and any other option on a consumer endpoint fails the Messaging subsystem at startup, as on master, while the repository runs.
 */
@Category(NeverRunsTests.class)
public class MessagingEndpointOptionsTest
{
    private static final String RENDITION_EVENTS = "acs-repo-rendition-events-test";
    private static final long TIMEOUT_MS = 30_000;

    private final EmbeddedBroker broker = new EmbeddedBroker();
    private final List<GenericXmlApplicationContext> repositories = new ArrayList<>();

    @After
    public void tearDown() throws Exception
    {
        repositories.forEach(GenericXmlApplicationContext::close);
        broker.close();
    }

    @Test
    public void consumerEndpointSetsTheNumberOfConsumersAsCamelDid() throws Exception
    {
        broker.start();

        repository("acs.repo.rendition.events.endpoint", "jms:" + RENDITION_EVENTS + "?jmsMessageType=Text&concurrentConsumers=3");

        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (broker.consumerCount(RENDITION_EVENTS) < 3 && System.currentTimeMillis() < deadline)
        {
            Thread.sleep(100);
        }
        assertEquals(3, broker.consumerCount(RENDITION_EVENTS));
    }

    @Test
    public void anUnsupportedOptionOnAConsumerEndpointFailsOnlyTheMessagingSubsystem()
    {
        GenericXmlApplicationContext repository = repository("acs.repo.transform.request.endpoint", "jms:acs-repo-transform-request-test?concurrentConsumer=3");

        assertTrue("the repository runs", repository.isActive());
        ChildApplicationContextFactory messaging = repository.getBean("Messaging", ChildApplicationContextFactory.class);
        RuntimeException failure = assertThrows(RuntimeException.class, messaging::getApplicationContext);
        Throwable cause = failure;
        while (cause != null && !(cause instanceof IllegalArgumentException))
        {
            cause = cause.getCause();
        }
        assertTrue(String.valueOf(failure), cause != null && cause.getMessage().contains("'concurrentConsumer=3'"));
    }

    private GenericXmlApplicationContext repository(String property, String endpoint)
    {
        Properties overrides = new Properties();
        overrides.setProperty("messaging.broker.url", broker.url());
        overrides.setProperty(property, endpoint);
        GenericXmlApplicationContext repository = new GenericXmlApplicationContext();
        repository.getBeanFactory().registerSingleton("messagingTestOverrides", overrides);
        repository.load("classpath:messaging-repository-test-context.xml");
        repositories.add(repository);
        repository.refresh();
        return repository;
    }
}
