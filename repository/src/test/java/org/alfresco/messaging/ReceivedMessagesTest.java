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

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

import static org.awaitility.Awaitility.await;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import static org.alfresco.messaging.TestJmsClient.DEAD_LETTER_QUEUE;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Message;
import jakarta.jms.Queue;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.command.ActiveMQQueue;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jms.listener.DefaultMessageListenerContainer;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.test.util.ReflectionTestUtils;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.repo.rendition2.RenditionService2Impl;
import org.alfresco.repo.rendition2.TransformDefinition;
import org.alfresco.repo.rendition2.TransformRequest;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.util.GUID;
import org.alfresco.util.testing.category.NeverRunsTests;

/**
 * How the repository consumes the queues it listens to on a running broker: what reaches the processors, in which order, and what is redelivered.
 */
@RunWith(SpringJUnit4ClassRunner.class)
@Category(NeverRunsTests.class)
@ContextConfiguration(locations = "/messaging-broker-test-context.xml")
public class ReceivedMessagesTest
{
    private static final Queue CONTENT_UPDATES = new ActiveMQQueue("acs-repo-rendition-events-test");
    private static final Queue TRANSFORM_REQUESTS = new ActiveMQQueue("acs-repo-transform-request-test");
    private static final long TIMEOUT_MS = 10_000;
    /** Long enough for ActiveMQ's default redelivery policy (6 redeliveries) to dead-letter a message. */
    private static final long REDELIVERY_WINDOW_MS = 10_000;

    @Autowired
    private RenditionService2Impl renditionService2;
    @Autowired
    @Qualifier("alfrescoEventObjectMapper") private ObjectMapper objectMapper;
    @Autowired
    @Qualifier("activeMqConnectionFactory") private ConnectionFactory connectionFactory;
    @Autowired
    private DefaultMessageListenerContainer renditionEventsListenerContainer;
    @Autowired
    private DefaultMessageListenerContainer transformRequestListenerContainer;

    private TestJmsClient client;
    private String testId;

    @Before
    public void setUp() throws Exception
    {
        reset(renditionService2);
        client = new TestJmsClient(connectionFactory);
        testId = GUID.generate();
    }

    @After
    public void tearDown() throws Exception
    {
        client.close();
    }

    @Test
    public void contentUpdateEventIsProcessed() throws Exception
    {
        NodeRef nodeRef = newNodeRef();

        client.sendText(CONTENT_UPDATES, contentUpdate(nodeRef), testId);

        verify(renditionService2, timeout(TIMEOUT_MS)).onContentUpdate(nodeRef, true);
    }

    @Test
    public void transformRequestIsProcessed() throws Exception
    {
        NodeRef nodeRef = newNodeRef();
        TransformRequest request = new TransformRequest();
        request.setRequestId(testId);
        request.setNodeRef(nodeRef.toString());
        request.setTargetMediaType("application/pdf");
        request.setReplyQueue("jms:reply-" + testId);
        request.setClientData("client data");

        client.sendText(TRANSFORM_REQUESTS, objectMapper.writeValueAsString(request), testId);

        ArgumentCaptor<TransformDefinition> definition = ArgumentCaptor.forClass(TransformDefinition.class);
        verify(renditionService2, timeout(TIMEOUT_MS)).transform(eq(nodeRef), definition.capture());
        assertEquals(testId, definition.getValue().getRequestId());
        assertEquals("reply-" + testId, definition.getValue().getReplyQueue());
        assertEquals("client data", definition.getValue().getClientData());
        assertEquals("application/pdf", definition.getValue().getTargetMimetype());
    }

    @Test
    public void messagesOfAQueueAreProcessedOneAtATime() throws Exception
    {
        List<NodeRef> nodeRefs = Stream.generate(ReceivedMessagesTest::newNodeRef).limit(5).toList();
        AtomicInteger running = new AtomicInteger();
        AtomicInteger maxRunning = new AtomicInteger();
        CountDownLatch processed = new CountDownLatch(nodeRefs.size());
        doAnswer(invocation -> {
            maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
            Thread.sleep(200);
            running.decrementAndGet();
            processed.countDown();
            return null;
        }).when(renditionService2).onContentUpdate(argThat(nodeRefs::contains), anyBoolean());

        for (NodeRef nodeRef : nodeRefs)
        {
            client.sendText(CONTENT_UPDATES, contentUpdate(nodeRef), testId);
        }

        assertTrue("Not all processed", processed.await(TIMEOUT_MS, MILLISECONDS));
        assertEquals(1, maxRunning.get());
    }

    @Test
    public void messageWhoseProcessingFailsIsNotRedelivered() throws Exception
    {
        NodeRef nodeRef = newNodeRef();
        doThrow(new AlfrescoRuntimeException("Processing failed in a test")).when(renditionService2).onContentUpdate(nodeRef, true);

        client.sendText(CONTENT_UPDATES, contentUpdate(nodeRef), testId);

        verify(renditionService2, timeout(TIMEOUT_MS)).onContentUpdate(nodeRef, true);
        verify(renditionService2, after(REDELIVERY_WINDOW_MS).times(1)).onContentUpdate(nodeRef, true);
        assertFalse(client.contains(DEAD_LETTER_QUEUE, testId));
    }

    @Test
    public void textThatIsNotAnEventIsDroppedWithoutRedelivery() throws Exception
    {
        client.sendText(CONTENT_UPDATES, "not an event", testId);

        await().atMost(TIMEOUT_MS, MILLISECONDS).until(() -> !client.contains(CONTENT_UPDATES, testId));
        Thread.sleep(REDELIVERY_WINDOW_MS);
        assertFalse(client.contains(CONTENT_UPDATES, testId));
        assertFalse(client.contains(DEAD_LETTER_QUEUE, testId));
        verify(renditionService2, never()).onContentUpdate(any(), anyBoolean());
    }

    @Test
    public void messageThatIsNotTextGoesToTheDeadLetterQueueAfterSixRedeliveries() throws Exception
    {
        NodeRef nodeRef = newNodeRef();

        client.sendBytes(CONTENT_UPDATES, contentUpdate(nodeRef).getBytes(UTF_8), testId);

        Message deadLetter = client.receive(DEAD_LETTER_QUEUE, testId, 3 * REDELIVERY_WINDOW_MS);
        assertNotNull("Not dead-lettered", deadLetter);
        String cause = deadLetter.getStringProperty("dlqDeliveryFailureCause");
        assertTrue(cause, cause.contains("maximumRedeliveries = 6"));
        verify(renditionService2, never()).onContentUpdate(eq(nodeRef), anyBoolean());
    }

    @Test
    public void objectMessageGoesToTheDeadLetterQueueAfterSixRedeliveries() throws Exception
    {
        NodeRef nodeRef = newNodeRef();

        client.sendObject(CONTENT_UPDATES, contentUpdate(nodeRef), testId);

        assertNotNull("Not dead-lettered", client.receive(DEAD_LETTER_QUEUE, testId, 3 * REDELIVERY_WINDOW_MS));
        verify(renditionService2, never()).onContentUpdate(eq(nodeRef), anyBoolean());
    }

    @Test
    public void listenersRefuseObjectMessages()
    {
        for (DefaultMessageListenerContainer container : List.of(renditionEventsListenerContainer, transformRequestListenerContainer))
        {
            assertTrue(String.valueOf(container.getDestination()),
                    ReflectionTestUtils.getField(container.getMessageListener(), "messageConverter") instanceof NoObjectMessageConverter);
        }
    }

    private String contentUpdate(NodeRef nodeRef) throws Exception
    {
        OnContentUpdatePolicyEvent event = new OnContentUpdatePolicyEvent();
        event.setId(GUID.generate());
        event.setNodeRef(nodeRef.toString());
        event.setNewContent(true);
        return objectMapper.writeValueAsString(event);
    }

    private static NodeRef newNodeRef()
    {
        return new NodeRef("workspace://SpacesStore/" + GUID.generate());
    }
}
