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

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import jakarta.jms.Destination;

import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTopic;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

/**
 * Resolves the messaging endpoints the repository is configured with, such as {@code amqp:topic:alfresco.repo.event2} or {@code jms:acs-repo-rendition-events}, to ActiveMQ destinations.
 * <p>
 * An endpoint is an optional {@code jms:}, {@code activemq:} or {@code amqp:} prefix, an optional {@code queue:} or {@code topic:}, the destination name and optional options. A destination without {@code topic:} is a queue. Slashes after a prefix are ignored, as Camel did, so {@code jms://name} and {@code jms:queue://name} name the same queue.
 * <p>
 * Options the repository does not use, such as Camel's {@code jmsMessageType} or {@code preserveMessageQos}, are ignored with a warning.
 */
public final class JmsDestinations
{
    private static final Log LOG = LogFactory.getLog(JmsDestinations.class);
    private static final Pattern ENDPOINT = Pattern.compile("^(?:(?:jms|activemq|amqp):(?://)?)?(?:(queue|topic):/*)?([^:?/][^:?]*)(?:\\?(.*))?$");

    private JmsDestinations()
    {}

    /**
     * @throws IllegalArgumentException
     *             if the endpoint is not supported
     */
    public static Destination resolve(String endpoint)
    {
        Endpoint parsed = parse(endpoint);
        List<String> ignored = parsed.options().ignored();
        if (!ignored.isEmpty())
        {
            String ignoredOptions = ignored.stream().map(name -> "'" + name + "'").collect(Collectors.joining(", "));
            LOG.warn("Messaging endpoint '" + withoutOptions(endpoint) + "': ignoring options the repository does not use: "
                    + ignoredOptions);
        }
        return parsed.topic() ? new ActiveMQTopic(parsed.name()) : new ActiveMQQueue(parsed.name());
    }

    /**
     * The number of consumers of an endpoint the repository listens to, in the "lower-upper" form of {@link org.springframework.jms.listener.DefaultMessageListenerContainer#setConcurrency(String)}: one unless the endpoint sets {@code concurrentConsumers}, up to {@code maxConcurrentConsumers} when the load needs more, as Camel did.
     *
     * @throws IllegalArgumentException
     *             if the endpoint is not supported
     */
    public static String concurrency(String endpoint)
    {
        EndpointOptions options = parse(endpoint).options();
        return options.concurrentConsumers() + "-" + options.maxConcurrentConsumers();
    }

    /**
     * Resolves a reply queue named in a received message, in a form {@link #resolve(String)} accepts, such as ActiveMQ's {@code queue://name}. Such a name is not trusted, so only a single queue without options is accepted: ActiveMQ reads a comma as a list of destinations, which could include a topic.
     *
     * @throws IllegalArgumentException
     *             if the name is not a single queue
     */
    public static ActiveMQQueue resolveReplyQueue(String name)
    {
        Matcher matcher = match(name);
        if ("topic".equals(matcher.group(1)) || matcher.group(3) != null || matcher.group(2).contains(","))
        {
            throw unsupported(name, "a reply queue must name a single queue without options");
        }
        return new ActiveMQQueue(matcher.group(2));
    }

    private record Endpoint(boolean topic, String name, EndpointOptions options)
    {}

    private static Endpoint parse(String endpoint)
    {
        Matcher matcher = match(endpoint);
        EndpointOptions options = EndpointOptions.parse(matcher.group(3));
        List<String> problems = options.problems();
        if (!problems.isEmpty())
        {
            throw unsupported(endpoint, String.join("; ", problems));
        }
        return new Endpoint("topic".equals(matcher.group(1)), matcher.group(2), options);
    }

    private static Matcher match(String endpoint)
    {
        Matcher matcher = ENDPOINT.matcher(endpoint == null ? "" : endpoint.trim());
        if (!matcher.matches())
        {
            throw unsupported(endpoint, "expected [jms:|activemq:|amqp:][queue:|topic:]name[?options]");
        }
        return matcher;
    }

    private static IllegalArgumentException unsupported(String endpoint, String reason)
    {
        return new IllegalArgumentException("Unsupported messaging endpoint '" + withoutOptions(endpoint) + "': " + reason);
    }

    /**
     * The endpoint without its options, which may hold values such as Camel's {@code password} that must not be logged.
     */
    private static String withoutOptions(String endpoint)
    {
        int options = endpoint == null ? -1 : endpoint.indexOf('?');
        return options < 0 ? endpoint : endpoint.substring(0, options);
    }
}
