/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2025 Alfresco Software Limited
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

import java.util.Optional;
import java.util.concurrent.Callable;

import org.alfresco.error.AlfrescoRuntimeException;
import org.alfresco.repo.event.v1.model.RepoEvent;
import org.alfresco.util.PropertyCheck;

/**
 * Sends a message to a destination in the current thread.
 */
public class DirectEventSender implements EventSender
{
    protected final Event2MessageProducer event2MessageProducer;

    public DirectEventSender(Event2MessageProducer event2MessageProducer)
    {
        PropertyCheck.mandatory(this, "event2MessageProducer", event2MessageProducer);
        this.event2MessageProducer = event2MessageProducer;
    }

    /**
     * Sends the event with the headers that can be read from the event itself, see {@link Event2Message#of(RepoEvent)}.
     */
    @Override
    public void accept(Callable<Optional<RepoEvent<?>>> eventProducer)
    {
        acceptMessage(() -> eventProducer.call().map(Event2Message::of));
    }

    @Override
    public void acceptMessage(Callable<Optional<Event2Message>> messageProducer)
    {
        try
        {
            messageProducer.call().ifPresent(this::send);
        }
        catch (RuntimeException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new AlfrescoRuntimeException("Unexpected error while executing maker function for repository event", e);
        }
    }

    /**
     * Sends the event and its headers to the event2 topic.
     */
    protected void send(Event2Message message)
    {
        event2MessageProducer.send(message.getEvent(), message.getHeaders());
    }
}
