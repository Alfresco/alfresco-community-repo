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
package org.alfresco.repo.search.impl.elasticsearch.query.fingerprint;

import org.apache.lucene.search.Query;

import org.alfresco.repo.search.impl.elasticsearch.query.UnsupportedSearchFeatureException;

/**
 * Builds the query for a {@code FINGERPRINT} clause.
 */
@SuppressWarnings("PMD.ImplicitFunctionalInterface")
public interface FingerprintQueryFactory
{
    /**
     * Builds the query that finds the documents matching the referenced node's fingerprint.
     * <p>
     * The returned query is converted to text with {@link Query#toString()} and sent to Elasticsearch as a {@code query_string} query. {@code toString()} does not escape values, so escape {@code query_string} special characters in every term, for example the {@code /} in {@code default-v1/sha256}.
     *
     * @param clause
     *            the parsed {@code FINGERPRINT} clause
     * @return the query
     * @throws UnsupportedSearchFeatureException
     *             if this edition or configuration does not support the requested match
     */
    Query create(FingerprintClause clause);
}
