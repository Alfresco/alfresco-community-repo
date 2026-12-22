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
package org.alfresco.repo.rendition2;

import jakarta.jms.Destination;

import org.alfresco.model.RenditionModel;
import org.alfresco.repo.content.ContentServicePolicies.OnContentUpdatePolicy;
import org.alfresco.repo.policy.Behaviour.NotificationFrequency;
import org.alfresco.repo.policy.BehaviourDefinition;
import org.alfresco.repo.policy.ClassBehaviourBinding;
import org.alfresco.repo.policy.JavaBehaviour;
import org.alfresco.repo.policy.PolicyComponent;
import org.alfresco.repo.rawevents.TransactionAwareEventProducer;
import org.alfresco.repo.rawevents.types.EventType;
import org.alfresco.repo.rawevents.types.OnContentUpdatePolicyEvent;
import org.alfresco.repo.security.authentication.AuthenticationUtil;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.util.GUID;

/**
 * Sends a content updated event to the destination when the content of a node with renditions changes. {@link RenditionEventProcessor} consumes it.
 * <p>
 * Bound while the Messaging subsystem runs, and unbound when it stops, so a restart does not bind it twice.
 */
public class RenditionContentUpdateEvents implements OnContentUpdatePolicy
{
    private PolicyComponent policyComponent;
    private TransactionAwareEventProducer transactionAwareEventProducer;
    private Destination destination;
    private BehaviourDefinition<ClassBehaviourBinding> behaviour;

    public void setPolicyComponent(PolicyComponent policyComponent)
    {
        this.policyComponent = policyComponent;
    }

    public void setTransactionAwareEventProducer(TransactionAwareEventProducer transactionAwareEventProducer)
    {
        this.transactionAwareEventProducer = transactionAwareEventProducer;
    }

    public void setDestination(Destination destination)
    {
        this.destination = destination;
    }

    public void bind()
    {
        behaviour = policyComponent.bindClassBehaviour(QNAME, RenditionModel.ASPECT_RENDITIONED,
                new JavaBehaviour(this, "onContentUpdate", NotificationFrequency.EVERY_EVENT));
    }

    public void unbind()
    {
        if (behaviour != null)
        {
            policyComponent.removeClassDefinition(behaviour);
            behaviour = null;
        }
    }

    @Override
    public void onContentUpdate(NodeRef nodeRef, boolean newContent)
    {
        OnContentUpdatePolicyEvent event = createOnContentUpdateEvent(nodeRef, newContent);
        transactionAwareEventProducer.send(destination, event);
    }

    private OnContentUpdatePolicyEvent createOnContentUpdateEvent(NodeRef sourceNodeRef, boolean newContent)
    {
        OnContentUpdatePolicyEvent event = new OnContentUpdatePolicyEvent();

        // Raw event specific
        event.setId(GUID.generate());
        event.setType(EventType.CONTENT_UPDATED.toString());
        event.setAuthenticatedUser(AuthenticationUtil.getFullyAuthenticatedUser());
        event.setExecutingUser(AuthenticationUtil.getRunAsUser());
        event.setTimestamp(System.currentTimeMillis());
        event.setSchema(1);

        // On content update policy event specific
        event.setNodeRef(sourceNodeRef.toString());
        event.setNewContent(newContent);
        return event;
    }
}
