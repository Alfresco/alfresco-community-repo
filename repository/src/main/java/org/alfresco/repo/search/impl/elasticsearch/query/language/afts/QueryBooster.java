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
package org.alfresco.repo.search.impl.elasticsearch.query.language.afts;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.opensearch.client.opensearch._types.query_dsl.IntervalsQuery;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch._types.query_dsl.QueryBase;
import org.opensearch.client.opensearch._types.query_dsl.QueryVariant;
import org.opensearch.client.util.ObjectBuilder;
import org.opensearch.client.util.ToCopyableBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.ReflectionUtils;

import org.alfresco.error.AlfrescoRuntimeException;

/**
 * Helper class to add a boost to a query.
 */
public class QueryBooster extends QueryBase
{
    private static final Logger LOGGER = LoggerFactory.getLogger(QueryBooster.class);
    private static final Map<Class<?>, Optional<Method>> BOOST_SETTER_CACHE = new ConcurrentHashMap<>();

    private QueryBooster()
    {
        super(null);
        throw new AlfrescoRuntimeException("Do not instantiate this class.");
    }

    public static Query boost(Query query, float boost)
    {
        return getQueryBuilder(query)
                .flatMap(builder -> applyBoost(builder, boost))
                .or(() -> findBoostField(query).map(boostField -> boost(boostField, query, boost)))
                .orElse(query);
    }

    private static Optional<ObjectBuilder<?>> getQueryBuilder(Query query)
    {
        Object variant = query._get();
        if (variant instanceof ToCopyableBuilder<?, ?> copyable)
        {
            return Optional.of(copyable.toBuilder());
        }
        // IntervalsQuery has toBuilder() but does not implement ToCopyableBuilder.
        if (variant instanceof IntervalsQuery intervals)
        {
            return Optional.of(intervals.toBuilder());
        }
        return Optional.empty();
    }

    private static Optional<Query> applyBoost(ObjectBuilder<?> builder, float boost)
    {
        if (builder instanceof QueryBase.AbstractBuilder<?> queryBaseBuilder)
        {
            queryBaseBuilder.boost(boost);
        }
        else if (!invokeBoostSetter(builder, boost))
        {
            return Optional.empty();
        }
        return Optional.of(((QueryVariant) builder.build()).toQuery());
    }

    private static boolean invokeBoostSetter(ObjectBuilder<?> builder, float boost)
    {
        // Variants outside QueryBase (e.g. TermsQuery) declare their own boost(Float).
        Optional<Method> setter = BOOST_SETTER_CACHE.computeIfAbsent(builder.getClass(),
                clazz -> Optional.ofNullable(ReflectionUtils.findMethod(clazz, "boost", Float.class)));
        if (setter.isEmpty())
        {
            LOGGER.debug("No boost(Float) on {}; query left unboosted.", builder.getClass().getName());
            return false;
        }
        try
        {
            ReflectionUtils.invokeMethod(setter.get(), builder, boost);
            return true;
        }
        catch (RuntimeException e)
        {
            LOGGER.warn("Failed to set boost on {}; query left unboosted.", builder.getClass().getName(), e);
            return false;
        }
    }

    private static Query boost(Field boostField, Query query, float boost)
    {
        try
        {
            ReflectionUtils.setField(boostField, query, boost);
        }
        catch (Exception e)
        {
            LOGGER.debug("Failed to set boost field on existing query.", e);
        }

        return query;
    }

    private static Optional<Field> findBoostField(Query query)
    {
        return Optional.ofNullable(ReflectionUtils.findField(query.getClass(), "boost"));
    }
}
