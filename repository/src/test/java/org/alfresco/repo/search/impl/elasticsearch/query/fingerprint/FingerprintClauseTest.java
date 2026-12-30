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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.type;

import java.util.List;
import java.util.OptionalInt;

import org.assertj.core.api.SoftAssertions;
import org.junit.Test;

import org.alfresco.repo.search.QueryParserException;

public class FingerprintClauseTest
{
    private static final String NODE_ID = "1a0b110f-1e09-4ca2-b367-fe25e4964a4e";
    private static final String NODE_REF = "workspace://SpacesStore/" + NODE_ID;

    @Test
    public void shouldParseNodeIdentifier()
    {
        assertThat(FingerprintClause.parse(NODE_ID)).isEqualTo(new FingerprintClause(NODE_ID, OptionalInt.empty(), OptionalInt.empty()));
    }

    @Test
    public void shouldParseNodeReference()
    {
        assertThat(FingerprintClause.parse(NODE_REF)).isEqualTo(new FingerprintClause(NODE_REF, OptionalInt.empty(), OptionalInt.empty()));
    }

    @Test
    public void shouldParseNodeIdentifierWithOverlap()
    {
        assertThat(FingerprintClause.parse(NODE_ID + "_60")).isEqualTo(new FingerprintClause(NODE_ID, OptionalInt.of(60), OptionalInt.empty()));
    }

    @Test
    public void shouldParseNodeReferenceWithOverlap()
    {
        assertThat(FingerprintClause.parse(NODE_REF + "_60")).isEqualTo(new FingerprintClause(NODE_REF, OptionalInt.of(60), OptionalInt.empty()));
    }

    @Test
    public void shouldParseNodeIdentifierWithOverlapAndProbability()
    {
        assertThat(FingerprintClause.parse(NODE_ID + "_60_80")).isEqualTo(new FingerprintClause(NODE_ID, OptionalInt.of(60), OptionalInt.of(80)));
    }

    @Test
    public void shouldParseNodeReferenceWithOverlapAndProbability()
    {
        assertThat(FingerprintClause.parse(NODE_REF + "_60_80")).isEqualTo(new FingerprintClause(NODE_REF, OptionalInt.of(60), OptionalInt.of(80)));
    }

    @Test
    public void shouldParseNodeReferenceInStoreWithUnderscore()
    {
        String nodeRef = "workspace://Test_1234/" + NODE_ID;

        assertThat(FingerprintClause.parse(nodeRef)).isEqualTo(new FingerprintClause(nodeRef, OptionalInt.empty(), OptionalInt.empty()));
        assertThat(FingerprintClause.parse(nodeRef + "_60_80")).isEqualTo(new FingerprintClause(nodeRef, OptionalInt.of(60), OptionalInt.of(80)));
    }

    @Test
    public void shouldAcceptBoundaryPercentages()
    {
        assertThat(FingerprintClause.parse(NODE_ID + "_1_100")).isEqualTo(new FingerprintClause(NODE_ID, OptionalInt.of(1), OptionalInt.of(100)));
        assertThat(FingerprintClause.parse(NODE_ID + "_100_1")).isEqualTo(new FingerprintClause(NODE_ID, OptionalInt.of(100), OptionalInt.of(1)));
    }

    @Test
    public void shouldRejectInvalidInputWithBadRequest()
    {
        List<String> invalidInputs = List.of(
                "",
                "   ",
                "_60",
                NODE_ID + "_",
                NODE_ID + "_60_",
                NODE_ID + "_60_80_90",
                NODE_ID + "_0",
                NODE_ID + "_101",
                NODE_ID + "_-5",
                NODE_ID + "_+60",
                NODE_ID + "_0.6",
                NODE_ID + "_60.5",
                NODE_ID + "_060",
                NODE_ID + "_60_080",
                NODE_ID + "_abc",
                NODE_ID + "_60_0",
                NODE_ID + "_60_101",
                NODE_ID + "_60_abc",
                "workspace://SpacesStore/",
                "workspace://SpacesStore/_60",
                "not-a-store://" + NODE_ID);

        SoftAssertions softly = new SoftAssertions();
        for (String input : invalidInputs)
        {
            softly.assertThatThrownBy(() -> FingerprintClause.parse(input))
                    .as("status for \"%s\"", input)
                    .asInstanceOf(type(QueryParserException.class))
                    .extracting(QueryParserException::getHttpStatusCode)
                    .isEqualTo(SC_BAD_REQUEST);
        }
        softly.assertAll();
    }

    @Test
    public void shouldBeExactMatchWithoutOverlap()
    {
        assertThat(FingerprintClause.parse(NODE_ID).isExactMatch()).isTrue();
    }

    @Test
    public void shouldBeExactMatchWithFullOverlap()
    {
        assertThat(FingerprintClause.parse(NODE_ID + "_100").isExactMatch()).isTrue();
    }

    @Test
    public void shouldBeNearDuplicateMatchWithPartialOverlap()
    {
        assertThat(FingerprintClause.parse(NODE_ID + "_99").isExactMatch()).isFalse();
    }
}
