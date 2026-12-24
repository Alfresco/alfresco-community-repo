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

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.alfresco.repo.event.v1.model.AbstractAssociationResource;
import org.alfresco.repo.event.v1.model.DataAttributes;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;
import org.alfresco.repo.event.v1.model.Resource;

/**
 * Builds the JMS headers sent with an event2 message, so consumers can filter with a message selector or in code without parsing the body.
 * <p>
 * {@link #forEvent(RepoEvent)} starts with the headers that can be read from the event itself. The caller adds the values that are not in the event (user, aspects, type hierarchy, legacy filter match), then calls {@link #build()}.
 * <p>
 * A header is left out when its value is unknown; it is never sent empty. List values are wrapped in commas, e.g. {@code ,cm:titled,sys:hidden,}, so a selector can match one entry with {@code LIKE '%,cm:titled,%'}.
 */
public final class Event2MessageHeaders
{
    /** The event {@code type}, e.g. {@code org.alfresco.event.node.Updated}. */
    public static final String EVENT_TYPE = "alfresco_eventType";
    /** The node type of a node event, e.g. {@code cm:content}. */
    public static final String NODE_TYPE = "alfresco_nodeType";
    /** The node type of a node event followed by all its parent types, e.g. {@code ,cm:content,cm:cmobject,sys:base,}. */
    public static final String NODE_TYPE_HIERARCHY = "alfresco_nodeTypeHierarchy";
    /** The association type of a child or peer association event, e.g. {@code cm:contains}. */
    public static final String ASSOC_TYPE = "alfresco_assocType";
    /** All aspects of the node in a node event, including those stripped from the event body by {@code repo.event2.filter.nodeAspects}, e.g. {@code ,cm:auditable,sys:hidden,}. */
    public static final String ASPECTS = "alfresco_aspects";
    /** The user who made the change, as checked by {@code repo.event2.filter.users}. */
    public static final String USER = "alfresco_user";
    /**
     * {@code true} when the event matches the {@code repo.event2.filter.nodeTypes}, {@code childAssocTypes} or {@code users} settings, i.e. ACS 26.x and earlier would not have sent it.
     *
     * @deprecated transition aid for 27.x only; removed in 28.1 together with {@code repo.event2.filter.enabled}.
     */
    @Deprecated
    public static final String LEGACY_FILTER_MATCH = "alfresco_legacyFilterMatch";

    private static final String LIST_DELIMITER = ",";

    private final Map<String, Object> headers = new LinkedHashMap<>();

    private Event2MessageHeaders(RepoEvent<?> event)
    {
        set(EVENT_TYPE, event.getType());

        final DataAttributes<?> data = event.getData();
        final Resource resource = data == null ? null : data.getResource();
        if (resource instanceof NodeResource nodeResource)
        {
            set(NODE_TYPE, nodeResource.getNodeType());
        }
        else if (resource instanceof AbstractAssociationResource associationResource)
        {
            set(ASSOC_TYPE, associationResource.getAssocType());
        }

        legacyFilterMatch(false);
    }

    /**
     * Starts the headers with what can be read from the event itself: the event type, the node type or association type, and {@link #LEGACY_FILTER_MATCH} {@code false}.
     *
     * @param event
     *            the event to describe
     */
    public static Event2MessageHeaders forEvent(RepoEvent<?> event)
    {
        return new Event2MessageHeaders(Objects.requireNonNull(event));
    }

    /**
     * @param user
     *            the user who made the change; left out when {@code null}
     */
    public Event2MessageHeaders user(String user)
    {
        return set(USER, user);
    }

    /**
     * @param typeHierarchy
     *            the node type followed by its parent types, e.g. {@code [cm:content, cm:cmobject, sys:base]}; the order is kept. Left out when {@code null} or empty
     */
    public Event2MessageHeaders nodeTypeHierarchy(List<String> typeHierarchy)
    {
        return set(NODE_TYPE_HIERARCHY, toListValue(typeHierarchy));
    }

    /**
     * @param aspects
     *            all aspects of the node, before stripping; sorted in the header. Left out when {@code null} or empty
     */
    public Event2MessageHeaders aspects(Collection<String> aspects)
    {
        return set(ASPECTS, aspects == null ? null : toListValue(aspects.stream().filter(Objects::nonNull).collect(Collectors.toCollection(TreeSet::new))));
    }

    /**
     * @param legacyFilterMatch
     *            whether the {@code repo.event2.filter.nodeTypes}, {@code childAssocTypes} or {@code users} settings match the event
     */
    public Event2MessageHeaders legacyFilterMatch(boolean legacyFilterMatch)
    {
        return set(LEGACY_FILTER_MATCH, legacyFilterMatch);
    }

    /**
     * @return the headers, unmodifiable
     */
    public Map<String, Object> build()
    {
        return Collections.unmodifiableMap(new LinkedHashMap<>(headers));
    }

    private Event2MessageHeaders set(String name, Object value)
    {
        if (value == null)
        {
            headers.remove(name);
        }
        else
        {
            headers.put(name, value);
        }
        return this;
    }

    private static String toListValue(Collection<String> values)
    {
        if (values == null)
        {
            return null;
        }
        final String joined = values.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.joining(LIST_DELIMITER));
        return joined.isEmpty() ? null : LIST_DELIMITER + joined + LIST_DELIMITER;
    }
}
