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

import static jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST;

import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.alfresco.repo.search.QueryParserException;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.StoreRef;

/**
 * A parsed {@code FINGERPRINT:} clause, either {@code <node id>} or the near-duplicate form {@code <node id>_<overlap>[_<probability>]}.
 */
public record FingerprintClause(String nodeIdentifier, OptionalInt overlap, OptionalInt probability)
{

    private static final String FORMAT = "<node id>[_<overlap>[_<probability>]], with overlap and probability as whole numbers from 1 to 100";
    private static final int FULL_OVERLAP = 100;
    private static final String PERCENTAGE = "100|[1-9][0-9]?";
    /** A store identifier may contain '_', so only the node ID after the last '/' is free of it. */
    private static final Pattern CLAUSE = Pattern.compile(
            "(?<node>(?:.*/)?[^/_]*)(?:_(?<overlap>" + PERCENTAGE + ")(?:_(?<probability>" + PERCENTAGE + "))?)?");

    /**
     * @throws QueryParserException
     *             with HTTP status 400 if the text does not match {@code <node id>[_<overlap>[_<probability>]]}, with overlap and probability as whole numbers from 1 to 100
     */
    public static FingerprintClause parse(String queryText)
    {
        Matcher clause = CLAUSE.matcher(queryText);
        if (!clause.matches() || !isNodeIdentifier(clause.group("node")))
        {
            throw invalid(queryText);
        }
        return new FingerprintClause(clause.group("node"), percentage(clause.group("overlap")), percentage(clause.group("probability")));
    }

    /** True for an exact-duplicate match; otherwise a near-duplicate match is requested. */
    public boolean isExactMatch()
    {
        return overlap.isEmpty() || overlap.getAsInt() == FULL_OVERLAP;
    }

    private static boolean isNodeIdentifier(String value)
    {
        return !value.isBlank() && (!value.contains(StoreRef.URI_FILLER) || NodeRef.isNodeRef(value));
    }

    private static OptionalInt percentage(String value)
    {
        return value == null ? OptionalInt.empty() : OptionalInt.of(Integer.parseInt(value));
    }

    private static QueryParserException invalid(String queryText)
    {
        return new QueryParserException("Invalid FINGERPRINT query \"" + queryText + "\": expected " + FORMAT + ".", SC_BAD_REQUEST);
    }
}
