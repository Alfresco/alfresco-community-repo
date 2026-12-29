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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import org.apache.activemq.command.ActiveMQQueue;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import org.alfresco.model.RenditionModel;
import org.alfresco.repo.content.ContentServicePolicies.OnContentUpdatePolicy;
import org.alfresco.repo.policy.Behaviour;
import org.alfresco.repo.policy.BehaviourDefinition;
import org.alfresco.repo.policy.ClassBehaviourBinding;
import org.alfresco.repo.policy.PolicyComponent;
import org.alfresco.repo.rawevents.TransactionAwareEventProducer;
import org.alfresco.repo.rawevents.types.EventType;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.service.cmr.repository.NodeRef;

public class RenditionContentUpdateEventsTest
{
    private static final ActiveMQQueue DESTINATION = new ActiveMQQueue("acs-repo-rendition-events");

    private final PolicyComponent policyComponent = mock(PolicyComponent.class);
    private final TransactionAwareEventProducer producer = mock(TransactionAwareEventProducer.class);
    private final RenditionContentUpdateEvents events = new RenditionContentUpdateEvents();

    @Before
    public void setUp()
    {
        events.setPolicyComponent(policyComponent);
        events.setTransactionAwareEventProducer(producer);
        events.setDestination(DESTINATION);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void behaviourIsUnboundOnceWhenTheSubsystemStops()
    {
        BehaviourDefinition<ClassBehaviourBinding> definition = mock(BehaviourDefinition.class);
        when(policyComponent.bindClassBehaviour(eq(OnContentUpdatePolicy.QNAME), eq(RenditionModel.ASPECT_RENDITIONED), any(Behaviour.class)))
                .thenReturn(definition);

        events.bind();
        events.unbind();
        events.unbind();

        verify(policyComponent).bindClassBehaviour(eq(OnContentUpdatePolicy.QNAME), eq(RenditionModel.ASPECT_RENDITIONED), any(Behaviour.class));
        verify(policyComponent).removeClassDefinition(definition);
        verifyNoMoreInteractions(policyComponent);
    }

    @Test
    public void contentUpdateSendsAnEventNamingTheNodeAndWhetherTheContentIsNew()
    {
        NodeRef nodeRef = new NodeRef("workspace://SpacesStore/test-id");

        boundBehaviour().getInterface(OnContentUpdatePolicy.class).onContentUpdate(nodeRef, true);

        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(producer).send(eq(DESTINATION), sent.capture());
        OnContentUpdatePolicyEvent event = (OnContentUpdatePolicyEvent) sent.getValue();
        assertEquals(nodeRef.toString(), event.getNodeRef());
        assertTrue(event.isNewContent());
        assertEquals(EventType.CONTENT_UPDATED.toString(), event.getType());
        assertNotNull(event.getId());
    }

    private Behaviour boundBehaviour()
    {
        events.bind();
        ArgumentCaptor<Behaviour> behaviour = ArgumentCaptor.forClass(Behaviour.class);
        verify(policyComponent).bindClassBehaviour(eq(OnContentUpdatePolicy.QNAME), eq(RenditionModel.ASPECT_RENDITIONED), behaviour.capture());
        return behaviour.getValue();
    }
}
