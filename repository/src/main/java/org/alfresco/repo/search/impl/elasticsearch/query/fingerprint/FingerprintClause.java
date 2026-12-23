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

import java.util.Optional;

/**
 * A parsed {@code FINGERPRINT:} clause, either {@code <node id>} or the near-duplicate form {@code <node id>_<overlap>[_<probability>]}.
 */
public record FingerprintClause(String nodeIdentifier, Optional<String> overlap)
{
    public static FingerprintClause parse(String queryText)
    {
        // TODO strip surrounding quotes, then split at the first '_': node references and UUIDs never contain one
        throw new UnsupportedOperationException("Not implemented yet");
    }

    /** True for an exact-duplicate match; otherwise a near-duplicate match is requested. */
    public boolean isExactMatch()
    {
        // TODO true if overlap is absent or 100%; as in Search and Insight Engine, 60 and 0.6 both mean 60%
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
