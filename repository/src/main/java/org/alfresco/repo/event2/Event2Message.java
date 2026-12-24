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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.alfresco.repo.event.v1.model.RepoEvent;

/**
 * A repository event together with the JMS headers ({@link Event2MessageHeaders}) to send with it.
 * <p>
 * The headers are worked out when the event is created, because some of them (e.g. the user) are not part of the event itself and would be lost by the time the event is sent, e.g. from the Enterprise outbox.
 */
public final class Event2Message
{
    private final RepoEvent<?> event;
    private final Map<String, Object> headers;

    public Event2Message(RepoEvent<?> event, Map<String, Object> headers)
    {
        this.event = Objects.requireNonNull(event);
        this.headers = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(headers)));
    }

    /**
     * @return a message with only the headers that can be read from the event itself, see {@link Event2MessageHeaders#forEvent(RepoEvent)}
     */
    public static Event2Message of(RepoEvent<?> event)
    {
        return new Event2Message(event, Event2MessageHeaders.forEvent(event).build());
    }

    public RepoEvent<?> getEvent()
    {
        return event;
    }

    /**
     * @return the headers, unmodifiable
     */
    public Map<String, Object> getHeaders()
    {
        return headers;
    }

    @Override
    public String toString()
    {
        return "Event2Message[headers=" + headers + ", event=" + event + "]";
    }
}
