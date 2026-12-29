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

import java.util.Arrays;
import java.util.OptionalInt;
import java.util.regex.Pattern;

import org.alfresco.repo.search.QueryParserException;
import org.alfresco.service.cmr.repository.NodeRef;
import org.alfresco.service.cmr.repository.StoreRef;

/**
 * A parsed {@code FINGERPRINT:} clause, either {@code <node id>} or the near-duplicate form {@code <node id>_<overlap>[_<probability>]}.
 */
public record FingerprintClause(String nodeIdentifier, OptionalInt overlap, OptionalInt probability)
{

    private static final String FORMAT = "<node id>[_<overlap>[_<probability>]]";
    private static final String PART_SEPARATOR = "_";
    private static final int MAX_PARTS = 3;
    private static final int OVERLAP_PART = 1;
    private static final int PROBABILITY_PART = 2;
    private static final int MIN_PERCENTAGE = 1;
    private static final int MAX_PERCENTAGE = 100;
    private static final int FULL_OVERLAP = MAX_PERCENTAGE;
    private static final Pattern UP_TO_THREE_DIGITS = Pattern.compile("[0-9]{1,3}");

    /**
     * @throws QueryParserException
     *             with HTTP status 400 if the text does not match {@code <node id>[_<overlap>[_<probability>]]}, with overlap and probability as whole numbers from 1 to 100
     */
    public static FingerprintClause parse(String queryText)
    {
        String[] parts = queryText.split(PART_SEPARATOR, -1);
        if (parts.length > MAX_PARTS || !isNodeIdentifier(parts[0]) || !areAllPercentages(parts))
        {
            throw invalid(queryText);
        }
        return new FingerprintClause(parts[0], percentageAt(parts, OVERLAP_PART), percentageAt(parts, PROBABILITY_PART));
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

    @SuppressWarnings("PMD.UseVarargs")
    private static boolean areAllPercentages(String[] parts)
    {
        return Arrays.stream(parts, OVERLAP_PART, parts.length).allMatch(FingerprintClause::isPercentage);
    }

    private static boolean isPercentage(String value)
    {
        if (!UP_TO_THREE_DIGITS.matcher(value).matches())
        {
            return false;
        }
        int percentage = Integer.parseInt(value);
        return percentage >= MIN_PERCENTAGE && percentage <= MAX_PERCENTAGE;
    }

    private static OptionalInt percentageAt(String[] parts, int index)
    {
        return index < parts.length ? OptionalInt.of(Integer.parseInt(parts[index])) : OptionalInt.empty();
    }

    private static QueryParserException invalid(String queryText)
    {
        return new QueryParserException("Invalid FINGERPRINT query \"" + queryText + "\": expected " + FORMAT
                + ", with overlap and probability as whole numbers from " + MIN_PERCENTAGE + " to " + MAX_PERCENTAGE + ".", SC_BAD_REQUEST);
    }
}
