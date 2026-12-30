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
package org.alfresco.repo.rawevents;

import java.util.Map;
import jakarta.jms.Destination;

import org.alfresco.messaging.JmsDestinations;
import org.alfresco.repo.policy.EventBehaviour;

/**
 * Abstract helper to send events to a {@link Destination}, with or without message headers. {@link JmsDestinations#resolve(String)} gives the destination of an endpoint such as {@code jms:acs-repo-rendition-events}.
 * <p>
 * A {@code String} event is sent as it is and any other event as JSON. {@link EventBehaviour} uses an event producer to send the events of a policy.
 */
public abstract class AbstractEventProducer
{
    public void send(Destination destination, Object event)
    {
        send(destination, event, Map.of());
    }

    public abstract void send(Destination destination, Object event, Map<String, Object> headers);
}
