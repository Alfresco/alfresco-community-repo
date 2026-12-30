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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The options of a messaging endpoint, the part after {@code ?}: {@code name=value} pairs separated by {@code &}.
 * <p>
 * The repository uses two of them, Camel's {@code concurrentConsumers} and {@code maxConcurrentConsumers}, which set the number of consumers of an endpoint it listens to. {@link #problems()} checks their values. Any other option is not checked; {@link #ignored()} names it.
 */
final class EndpointOptions
{
    private static final String CONCURRENT_CONSUMERS = "concurrentConsumers";
    private static final String MAX_CONCURRENT_CONSUMERS = "maxConcurrentConsumers";
    private static final Rule POSITIVE_NUMBER = new Rule(Pattern.compile("[1-9][0-9]{0,8}").asMatchPredicate(), "must be a positive number");
    /**
     * The options the repository uses, and the rule each value must follow.
     */
    private static final Map<String, Rule> RULES = Map.of(
            CONCURRENT_CONSUMERS, POSITIVE_NUMBER,
            MAX_CONCURRENT_CONSUMERS, POSITIVE_NUMBER);

    private final List<Option> options;

    private EndpointOptions(List<Option> options)
    {
        this.options = options;
    }

    /**
     * Splits the options without checking them. Empty options, as in {@code name?} or {@code name?a=1&}, are left out.
     */
    static EndpointOptions parse(String options)
    {
        return new EndpointOptions(options == null ? List.of() : Stream.of(options.split("&")).filter(option -> !option.isEmpty()).map(Option::parse).toList());
    }

    /**
     * What is wrong with the options the repository uses, each naming the option and why: a value its rule rejects, an option set more than once, or a {@code maxConcurrentConsumers} lower than {@code concurrentConsumers}. Empty when nothing is.
     */
    List<String> problems()
    {
        List<String> problems = new ArrayList<>();
        Set<String> accepted = new HashSet<>();
        for (Option option : options.stream().filter(option -> RULES.containsKey(option.name())).toList())
        {
            Rule rule = RULES.get(option.name());
            if (!rule.accepts(option.value()))
            {
                problems.add("'" + option + "' " + rule.requirement());
            }
            else if (!accepted.add(option.name()))
            {
                problems.add("'" + option + "' sets " + option.name() + " more than once");
            }
        }
        Optional<Integer> concurrent = count(CONCURRENT_CONSUMERS);
        Optional<Integer> max = count(MAX_CONCURRENT_CONSUMERS);
        if (concurrent.isPresent() && max.isPresent() && max.get() < concurrent.get())
        {
            problems.add("'" + MAX_CONCURRENT_CONSUMERS + "=" + max.get() + "' must not be lower than " + CONCURRENT_CONSUMERS);
        }
        return problems;
    }

    /**
     * The names of the options the repository does not use, each once.
     */
    List<String> ignored()
    {
        return options.stream().map(Option::name).filter(name -> !RULES.containsKey(name)).distinct().toList();
    }

    /**
     * {@code concurrentConsumers}, or one when it is not set, as in Camel.
     */
    int concurrentConsumers()
    {
        return count(CONCURRENT_CONSUMERS).orElse(1);
    }

    /**
     * {@code maxConcurrentConsumers}, or {@link #concurrentConsumers()} when it is not set, as in Camel.
     */
    int maxConcurrentConsumers()
    {
        return count(MAX_CONCURRENT_CONSUMERS).orElseGet(this::concurrentConsumers);
    }

    /**
     * The first value of a consumer count that follows its rule, so a wrong value is never read.
     */
    private Optional<Integer> count(String name)
    {
        return options.stream()
                .filter(option -> option.name().equals(name) && POSITIVE_NUMBER.accepts(option.value()))
                .findFirst()
                .map(option -> Integer.valueOf(option.value()));
    }

    /**
     * An option as written in an endpoint: {@code name=value}, or a name without a value.
     */
    private record Option(String name, String value)
    {
        static Option parse(String option)
        {
            int equals = option.indexOf('=');
            return equals < 0 ? new Option(option, null) : new Option(option.substring(0, equals), option.substring(equals + 1));
        }

        @Override
        public String toString()
        {
            return value == null ? name : name + "=" + value;
        }
    }

    /**
     * What the value of an option must be, and what is wrong when it is not.
     */
    private record Rule(Predicate<String> test, String requirement)
    {
        boolean accepts(String value)
        {
            return value != null && test.test(value);
        }
    }
}
