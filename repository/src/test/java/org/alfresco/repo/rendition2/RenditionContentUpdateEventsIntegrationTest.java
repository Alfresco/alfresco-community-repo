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
package org.alfresco.repo.rendition2;

import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.activemq.command.ActiveMQQueue;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;

import org.alfresco.messaging.EventMessage;
import org.alfresco.model.ContentModel;
import org.alfresco.model.RenditionModel;
import org.alfresco.repo.content.ContentServicePolicies.OnContentUpdatePolicy;
import org.alfresco.repo.management.subsystems.ChildApplicationContextFactory;
import org.alfresco.repo.policy.Behaviour;
import org.alfresco.repo.policy.BehaviourDefinition;
import org.alfresco.repo.policy.ClassBehaviourBinding;
import org.alfresco.repo.policy.EventBehaviour;
import org.alfresco.repo.policy.JavaBehaviour;
import org.alfresco.repo.policy.PolicyComponent;
import org.alfresco.repo.rawevents.PendingEventMessages;
import org.alfresco.repo.rawevents.TransactionAwareEventProducer;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.repo.security.authentication.AuthenticationComponent;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.repo.transaction.RetryingTransactionHelper;
import org.alfresco.service.cmr.repository.ContentData;
import org.alfresco.service.cmr.repository.ContentService;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.NodeService;
import org.alfresco.service.cmr.repository.StoreRef;
import org.alfresco.service.namespace.QName;
import org.alfresco.util.BaseSpringTest;
import org.alfresco.util.GUID;

/**
 * {@link RenditionContentUpdateEvents} with the repository context and the Messaging subsystem that binds it.
 */
public class RenditionContentUpdateEventsIntegrationTest extends BaseSpringTest
{
    private static final String TEST_NAMESPACE = "http://www.alfresco.org/test/RenditionContentUpdateEventsIntegrationTest";
    private static final ActiveMQQueue RENDITION_EVENTS = new ActiveMQQueue("acs-repo-rendition-events");
    private static final long TIMEOUT_SECONDS = 60;

    @Autowired
    private RetryingTransactionHelper retryingTransactionHelper;
    @Autowired
    private ContentService contentService;
    @Autowired
    private NodeService nodeService;
    @Autowired
    private AuthenticationComponent authenticationComponent;
    @Autowired
    private PolicyComponent policyComponent;
    @Autowired
    private TransactionAwareEventProducer transactionAwareEventProducer;

    @Before
    public void setUp()
    {
        authenticationComponent.setSystemUserAsCurrentUser();
    }

    @After
    public void tearDown()
    {
        authenticationComponent.clearCurrentSecurityContext();
    }

    /**
     * The behaviour is bound while the Messaging subsystem runs, so a restart must not bind it a second time.
     */
    @Test
    public void contentUpdateOfARenditionedNodeQueuesOneEventAfterAMessagingSubsystemRestart() throws IOException
    {
        ChildApplicationContextFactory messaging = applicationContext.getBean("Messaging", ChildApplicationContextFactory.class);
        try
        {
            messaging.stop();
        }
        finally
        {
            messaging.start();
        }
        NodeRef nodeRef = retryingTransactionHelper.doInTransaction(this::createRenditionedContentNode);

        List<EventMessage> eventMessages = updateContent(nodeRef);

        assertEquals(List.of(nodeRef.toString()), renditionEventNodes(eventMessages));
    }

    @Test
    public void aSlowExtensionEventBehaviourHoldsUpOnlyItsOwnThread() throws Exception
    {
        SlowExtension extension = new SlowExtension();
        String extensionEndpoint = "jms:" + getClass().getSimpleName() + "." + GUID.generate();

        assertHoldsUpOnlyItsOwnThread(extension, new EventBehaviour(transactionAwareEventProducer, extensionEndpoint, extension, "onContentUpdate"));
    }

    @Test
    public void aSlowExtensionJavaBehaviourHoldsUpOnlyItsOwnThread() throws Exception
    {
        SlowExtension extension = new SlowExtension();

        assertHoldsUpOnlyItsOwnThread(extension, new JavaBehaviour(extension, "onContentUpdate"));
    }

    /**
     * While the extension is busy with one user's update, another user updates another document: that update finishes, and both get their content-update event.
     */
    private void assertHoldsUpOnlyItsOwnThread(SlowExtension extension, Behaviour behaviour) throws Exception
    {
        NodeRef slowNode = retryingTransactionHelper.doInTransaction(this::createRenditionedContentNode);
        NodeRef otherNode = retryingTransactionHelper.doInTransaction(this::createRenditionedContentNode);
        extension.slowFor(slowNode);
        BehaviourDefinition<ClassBehaviourBinding> binding = policyComponent.bindClassBehaviour(OnContentUpdatePolicy.QNAME, ContentModel.TYPE_CONTENT, behaviour);
        // close() waits for the slow update, which the inner finally releases first
        try (ExecutorService firstUser = Executors.newSingleThreadExecutor())
        {
            try
            {
                Future<List<EventMessage>> slowUpdate = firstUser.submit(() -> AuthenticationUtil.runAsSystem(() -> updateContent(slowNode)));
                assertTrue("The extension was not called", extension.awaitSlowCall());

                long start = System.nanoTime();
                List<EventMessage> otherUpdate = updateContent(otherNode);
                long otherUpdateMillis = (System.nanoTime() - start) / 1_000_000;

                assertTrue("The other update took " + otherUpdateMillis + " ms", otherUpdateMillis < 10_000);
                assertFalse("The slow update ended before the extension was done", slowUpdate.isDone());
                assertEquals(List.of(otherNode.toString()), renditionEventNodes(otherUpdate));

                extension.release();
                assertEquals(List.of(slowNode.toString()), renditionEventNodes(slowUpdate.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)));
            }
            finally
            {
                extension.release();
                policyComponent.removeClassDefinition(binding);
            }
        }
    }

    private List<EventMessage> updateContent(NodeRef nodeRef)
    {
        return retryingTransactionHelper.doInTransaction(() -> {
            contentService.getWriter(nodeRef, ContentModel.PROP_CONTENT, true).putContent("content update");
            return PendingEventMessages.getEventMessages();
        });
    }

    private static List<String> renditionEventNodes(List<EventMessage> messages) throws IOException
    {
        List<String> nodes = new ArrayList<>();
        for (EventMessage message : messages)
        {
            if (RENDITION_EVENTS.equals(message.destination()))
            {
                nodes.add(new ObjectMapper().readValue(message.body(), OnContentUpdatePolicyEvent.class).getNodeRef());
            }
        }
        return nodes;
    }

    private NodeRef createRenditionedContentNode()
    {
        StoreRef storeRef = new StoreRef(StoreRef.PROTOCOL_WORKSPACE, getClass().getName());
        if (!nodeService.exists(storeRef))
        {
            storeRef = nodeService.createStore(storeRef.getProtocol(), storeRef.getIdentifier());
        }
        Map<QName, Serializable> properties = new HashMap<>();
        properties.put(ContentModel.PROP_CONTENT, new ContentData(null, "text/plain", 0L, "UTF-8", Locale.ENGLISH));
        NodeRef nodeRef = nodeService.createNode(nodeService.getRootNode(storeRef), ContentModel.ASSOC_CHILDREN, QName.createQName(TEST_NAMESPACE, GUID.generate()),
                ContentModel.TYPE_CONTENT, properties).getChildRef();
        nodeService.addAspect(nodeRef, RenditionModel.ASPECT_RENDITIONED, null);
        return nodeRef;
    }

    /**
     * An extension whose content-update behaviour takes long for one document. Public, because behaviours call it by reflection.
     */
    public static class SlowExtension
    {
        private final CountDownLatch slowCall = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);
        private volatile NodeRef slowNode;

        public String onContentUpdate(NodeRef nodeRef, boolean newContent) throws InterruptedException
        {
            if (nodeRef.equals(slowNode))
            {
                slowCall.countDown();
                released.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            return "extension event";
        }

        void slowFor(NodeRef nodeRef)
        {
            slowNode = nodeRef;
        }

        boolean awaitSlowCall() throws InterruptedException
        {
            return slowCall.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }

        void release()
        {
            released.countDown();
        }
    }
}
