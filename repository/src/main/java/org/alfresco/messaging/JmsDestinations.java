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

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jakarta.jms.Destination;

import org.apache.activemq.command.ActiveMQQueue;
import org.apache.activemq.command.ActiveMQTopic;

/**
 * Resolves the messaging endpoints the repository is configured with, such as {@code amqp:topic:alfresco.repo.event2} or {@code jms:acs-repo-rendition-events?jmsMessageType=Text}, to ActiveMQ destinations.
 * <p>
 * An endpoint is an optional {@code jms:}, {@code activemq:} or {@code amqp:} prefix, an optional {@code queue:} or {@code topic:}, the destination name and optional options. A destination without {@code topic:} is a queue. Unknown options are rejected rather than ignored, because they could have changed how messages were sent.
 * <p>
 * The options are {@code jmsMessageType=Text} and {@code preserveMessageQos=true}, which describe what the repository does anyway, and Camel's {@code concurrentConsumers} and {@code maxConcurrentConsumers}, which set the number of consumers of an endpoint the repository listens to.
 */
public final class JmsDestinations
{
    private static final Pattern ENDPOINT = Pattern.compile("^(?:(?:jms|activemq|amqp):)?(?:(queue|topic):)?([^:?/][^:?]*)(?:\\?(.*))?$");
    private static final Set<String> SUPPORTED_OPTIONS = Set.of("jmsMessageType=Text", "preserveMessageQos=true");
    private static final String CONCURRENT_CONSUMERS = "concurrentConsumers";
    private static final String MAX_CONCURRENT_CONSUMERS = "maxConcurrentConsumers";
    private static final String QUALIFIED_QUEUE_PREFIX = "queue://";

    private JmsDestinations()
    {}

    /**
     * @throws IllegalArgumentException
     *             if the endpoint is not supported
     */
    public static Destination resolve(String endpoint)
    {
        Matcher matcher = match(endpoint);
        concurrency(endpoint, matcher.group(3));
        String name = matcher.group(2);
        return "topic".equals(matcher.group(1)) ? new ActiveMQTopic(name) : new ActiveMQQueue(name);
    }

    /**
     * The number of consumers of an endpoint the repository listens to, in the "lower-upper" form of {@link org.springframework.jms.listener.DefaultMessageListenerContainer#setConcurrency(String)}: one unless the endpoint sets {@code concurrentConsumers}, up to {@code maxConcurrentConsumers} when the load needs more, as Camel did.
     *
     * @throws IllegalArgumentException
     *             if the endpoint is not supported
     */
    public static String concurrency(String endpoint)
    {
        return concurrency(endpoint, match(endpoint).group(3));
    }

    private static String concurrency(String endpoint, String options)
    {
        Map<String, Integer> counts = new HashMap<>();
        if (options != null)
        {
            for (String option : options.split("&", -1))
            {
                String name = option.substring(0, Math.max(option.indexOf('='), 0));
                if (CONCURRENT_CONSUMERS.equals(name) || MAX_CONCURRENT_CONSUMERS.equals(name))
                {
                    if (counts.put(name, positiveNumber(endpoint, option, name)) != null)
                    {
                        throw unsupported(endpoint, "option '" + name + "' is set more than once");
                    }
                }
                else if (!SUPPORTED_OPTIONS.contains(option))
                {
                    throw unsupported(endpoint, "option '" + option + "' is not supported, only " + SUPPORTED_OPTIONS + ", "
                            + CONCURRENT_CONSUMERS + " and " + MAX_CONCURRENT_CONSUMERS);
                }
            }
        }
        int concurrent = counts.getOrDefault(CONCURRENT_CONSUMERS, 1);
        int max = counts.getOrDefault(MAX_CONCURRENT_CONSUMERS, concurrent);
        if (max < concurrent)
        {
            throw unsupported(endpoint, MAX_CONCURRENT_CONSUMERS + " must not be lower than " + CONCURRENT_CONSUMERS);
        }
        return concurrent + "-" + max;
    }

    private static int positiveNumber(String endpoint, String option, String name)
    {
        String value = option.substring(name.length() + 1);
        if (!value.matches("[1-9][0-9]{0,8}"))
        {
            throw unsupported(endpoint, "option '" + option + "' must be a positive number");
        }
        return Integer.parseInt(value);
    }

    /**
     * Resolves a reply queue named in a received message, in a form {@link #resolve(String)} accepts or as ActiveMQ's {@code queue://name}. Such a name is not trusted, so only a single queue without options is accepted: ActiveMQ reads a comma as a list of destinations, which could include a topic.
     *
     * @throws IllegalArgumentException
     *             if the name is not a single queue
     */
    public static ActiveMQQueue resolveReplyQueue(String name)
    {
        Matcher matcher = match(name != null && name.startsWith(QUALIFIED_QUEUE_PREFIX) ? name.substring(QUALIFIED_QUEUE_PREFIX.length()) : name);
        if ("topic".equals(matcher.group(1)) || matcher.group(3) != null || matcher.group(2).contains(","))
        {
            throw unsupported(name, "a reply queue must name a single queue without options");
        }
        return new ActiveMQQueue(matcher.group(2));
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
        return new IllegalArgumentException("Unsupported messaging endpoint '" + endpoint + "': " + reason);
    }
}
