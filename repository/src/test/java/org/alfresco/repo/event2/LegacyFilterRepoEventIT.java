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
package org.alfresco.repo.event2;

import static java.util.concurrent.TimeUnit.SECONDS;

import static org.awaitility.Awaitility.await;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import jakarta.jms.Connection;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;

import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Value;

import org.alfresco.model.ContentModel;
import org.alfresco.model.ForumModel;
import org.alfresco.model.RenditionModel;
import org.alfresco.repo.event.v1.model.ChildAssociationResource;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.namespace.QName;

/**
 * Checks the JMS headers sent with event2 messages and the {@code repo.event2.filter.enabled} switch:
 * <ul>
 * <li>by default, events matching the {@code repo.event2.filter.nodeTypes}, {@code childAssocTypes} or {@code users} settings are sent with {@code alfresco_legacyFilterMatch=true};</li>
 * <li>listeners using the selector {@link #LEGACY_FILTERED_EVENTS_EXCLUDED} (like the other event2 tests) don't receive them;</li>
 * <li>with filtering enabled, these events are not sent at all (ACS 26.x behaviour);</li>
 * <li>by default, aspects and properties are not removed from the event (the base class turns this on for the other tests).</li>
 * </ul>
 * Uses its own listener without a selector, to see every message and its headers.
 */
@SuppressWarnings("deprecation")
public class LegacyFilterRepoEventIT extends AbstractContextAwareRepoEvent
{
    private static final Log LOG = LogFactory.getLog(LegacyFilterRepoEventIT.class);
    private static final String BROKER_URL = "tcp://localhost:61616";
    private static final String TOPIC_NAME = "alfresco.repo.event2";

    @Value("${messaging.broker.username}")
    private String brokerUsername;
    @Value("${messaging.broker.password}")
    private String brokerPassword;

    private Connection connection;
    private final List<ReceivedMessage> receivedMessages = new CopyOnWriteArrayList<>();

    @Before
    public void startListener() throws JMSException
    {
        connection = new ActiveMQConnectionFactory(brokerUsername, brokerPassword, BROKER_URL).createConnection(brokerUsername, brokerPassword);
        connection.start();
        final Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
        final MessageConsumer consumer = session.createConsumer(session.createTopic(TOPIC_NAME)); // no selector: every message
        consumer.setMessageListener(this::receive);
    }

    @After
    public void stopListener() throws JMSException
    {
        connection.close();
    }

    @Test
    public void shouldSendNodeOfFilteredTypeMarkedAsLegacyFilterMatch()
    {
        final NodeRef forum = createNode(ForumModel.TYPE_FORUM); // fm:* is in repo.event2.filter.nodeTypes

        final Map<String, Object> headers = awaitMessage(EventType.NODE_CREATED, isNode(forum)).headers();

        assertEquals(EventType.NODE_CREATED.getType(), headers.get(Event2MessageHeaders.EVENT_TYPE));
        assertEquals(true, headers.get(Event2MessageHeaders.LEGACY_FILTER_MATCH));
        assertEquals("fm:forum", headers.get(Event2MessageHeaders.NODE_TYPE));
        assertEquals(",fm:forum,cm:folder,cm:cmobject,sys:base,", headers.get(Event2MessageHeaders.NODE_TYPE_HIERARCHY));
        assertNotReceivedWithSelector(isNode(forum));
    }

    @Test
    public void shouldSendChildAssociationOfFilteredTypeMarkedAsLegacyFilterMatch()
    {
        final NodeRef source = createNode(ContentModel.TYPE_CONTENT);
        final NodeRef rendition = createNode(ContentModel.TYPE_CONTENT);
        retryingTransactionHelper.doInTransaction(() -> {
            nodeService.addAspect(source, RenditionModel.ASPECT_RENDITIONED, null);
            // rn:rendition is in repo.event2.filter.childAssocTypes; a secondary association so that it is not skipped as primary
            nodeService.addChild(source, rendition, RenditionModel.ASSOC_RENDITION, QName.createQName(TEST_NAMESPACE, "rendition"));
            return null;
        });

        final Map<String, Object> headers = awaitMessage(EventType.CHILD_ASSOC_CREATED, isChildAssociation(source, rendition)).headers();

        assertEquals(true, headers.get(Event2MessageHeaders.LEGACY_FILTER_MATCH));
        assertEquals("rn:rendition", headers.get(Event2MessageHeaders.ASSOC_TYPE));
        assertNull(headers.get(Event2MessageHeaders.NODE_TYPE));
        assertNull(headers.get(Event2MessageHeaders.NODE_TYPE_HIERARCHY));
        assertNull(headers.get(Event2MessageHeaders.ASPECTS));
        assertNotReceivedWithSelector(isChildAssociation(source, rendition));
    }

    @Test
    public void shouldSendAllHeadersWithEventNotMatchingTheFilters()
    {
        final NodeRef content = createNode(ContentModel.TYPE_CONTENT);

        final ReceivedMessage message = awaitMessage(EventType.NODE_CREATED, isNode(content));
        final Map<String, Object> headers = message.headers();

        assertEquals(EventType.NODE_CREATED.getType(), headers.get(Event2MessageHeaders.EVENT_TYPE));
        assertEquals(false, headers.get(Event2MessageHeaders.LEGACY_FILTER_MATCH));
        assertEquals("cm:content", headers.get(Event2MessageHeaders.NODE_TYPE));
        assertEquals(",cm:content,cm:cmobject,sys:base,", headers.get(Event2MessageHeaders.NODE_TYPE_HIERARCHY));
        assertEquals(AuthenticationUtil.getAdminUserName(), headers.get(Event2MessageHeaders.USER));

        // the aspects header has all aspects, also the sys:* ones removed from the event itself (stripping is on in these tests)
        final String aspects = (String) headers.get(Event2MessageHeaders.ASPECTS);
        assertTrue(aspects, aspects.contains(",cm:auditable,"));
        assertTrue(aspects, aspects.contains(",sys:referenceable,"));
        final NodeResource resource = (NodeResource) message.event().getData().getResource();
        assertTrue(resource.getAspectNames().contains("cm:auditable"));
        assertFalse(resource.getAspectNames().contains("sys:referenceable"));

        // and listeners using the selector receive it
        checkNumOfEvents(1);
        assertTrue(isNode(content).test(getRepoEvent(1)));
    }

    @Test
    public void shouldSendAllAspectsAndPropertiesWhenFilteringIsDisabled()
    {
        nodeResourceHelper.setFilteringEnabled(false); // the default; the base class turns it on, and back after the test
        final NodeRef content = createNode(ContentModel.TYPE_CONTENT);

        final NodeResource resource = (NodeResource) awaitMessage(EventType.NODE_CREATED, isNode(content)).event().getData().getResource();

        // sys:* aspects (repo.event2.filter.nodeAspects) and the built-in excluded properties are kept
        assertTrue(resource.getAspectNames().toString(), resource.getAspectNames().contains("sys:referenceable"));
        assertTrue(resource.getProperties().toString(), resource.getProperties().keySet().containsAll(List.of("sys:node-uuid", "cm:created", "cm:creator")));
    }

    @Test
    public void shouldNotSendEventsMatchingTheFiltersWhenFilteringIsEnabled()
    {
        final boolean filteringEnabled = eventGenerator.isFilteringEnabled();
        eventGenerator.setFilteringEnabled(true);
        try
        {
            final NodeRef forum = createNode(ForumModel.TYPE_FORUM);
            final NodeRef marker = createNode(ContentModel.TYPE_CONTENT);

            // events are sent in order: once the later marker event is received, the forum event would have been received too
            final Map<String, Object> markerHeaders = awaitMessage(EventType.NODE_CREATED, isNode(marker)).headers();

            assertEquals(false, markerHeaders.get(Event2MessageHeaders.LEGACY_FILTER_MATCH));
            assertTrue(findMessage(EventType.NODE_CREATED, isNode(forum)).isEmpty());
        }
        finally
        {
            eventGenerator.setFilteringEnabled(filteringEnabled);
        }
    }

    private void assertNotReceivedWithSelector(Predicate<RepoEvent<?>> filteredEvent)
    {
        // events are sent in order: once the later marker event is received with the selector, the filtered event would have been received too
        final NodeRef marker = createNode(ContentModel.TYPE_CONTENT);
        await().atMost(10, SECONDS).until(() -> getRepoEventsContainer().getEvents().stream().anyMatch(isNode(marker)));

        assertTrue(getRepoEventsContainer().getEvents().stream().noneMatch(filteredEvent));
    }

    private ReceivedMessage awaitMessage(EventType eventType, Predicate<RepoEvent<?>> isExpectedEvent)
    {
        return await().atMost(10, SECONDS).until(() -> findMessage(eventType, isExpectedEvent), Optional::isPresent).get();
    }

    private Optional<ReceivedMessage> findMessage(EventType eventType, Predicate<RepoEvent<?>> isExpectedEvent)
    {
        return receivedMessages.stream()
                .filter(message -> eventType.getType().equals(message.event().getType()) && isExpectedEvent.test(message.event()))
                .findFirst();
    }

    private static Predicate<RepoEvent<?>> isNode(NodeRef nodeRef)
    {
        return event -> event.getData() != null
                && event.getData().getResource() instanceof NodeResource resource
                && nodeRef.getId().equals(resource.getId());
    }

    private static Predicate<RepoEvent<?>> isChildAssociation(NodeRef parent, NodeRef child)
    {
        return event -> event.getData() != null
                && event.getData().getResource() instanceof ChildAssociationResource resource
                && resource.getParent() != null && parent.getId().equals(resource.getParent().getId())
                && resource.getChild() != null && child.getId().equals(resource.getChild().getId());
    }

    private void receive(Message message)
    {
        try
        {
            final Map<String, Object> headers = new HashMap<>();
            for (Object name : Collections.list(message.getPropertyNames()))
            {
                headers.put((String) name, message.getObjectProperty((String) name));
            }
            final RepoEvent<?> event = objectMapper.readValue(((TextMessage) message).getText(), RepoEvent.class);
            receivedMessages.add(new ReceivedMessage(event, headers));
        }
        catch (Exception e)
        {
            LOG.error("Cannot read the event2 message received by the test listener: " + message, e);
        }
    }

    private record ReceivedMessage(RepoEvent<?> event, Map<String, Object> headers)
    {}
}
