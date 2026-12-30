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
package org.alfresco.repo.search.impl.elasticsearch.query.language.afts;

import static jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;

import org.alfresco.repo.search.QueryParserException;
import org.alfresco.repo.search.impl.elasticsearch.query.UnsupportedSearchFeatureException;
import org.alfresco.repo.search.impl.elasticsearch.query.fingerprint.UnsupportedFingerprintQueryFactory;
import org.alfresco.repo.search.impl.elasticsearch.query.language.EsTypeResolver;
import org.alfresco.repo.search.impl.elasticsearch.util.MockNamespaceService;
import org.alfresco.service.cmr.dictionary.DictionaryService;
import org.alfresco.service.cmr.dictionary.PropertyDefinition;
import org.alfresco.service.cmr.search.SearchParameters;
import org.alfresco.service.cmr.site.SiteService;
import org.alfresco.service.namespace.NamespaceService;
import org.alfresco.service.namespace.QName;

public class FingerprintQueryTest
{
    private static final String NODE_ID = "1a0b110f-1e09-4ca2-b367-fe25e4964a4e";
    private static final String NODE_REF = "workspace://SpacesStore/" + NODE_ID;

    private AFTSQueryBuilder queryBuilder;

    @Before
    public void setUp()
    {
        MockNamespaceService namespaceService = new MockNamespaceService();
        namespaceService.registerNamespace(NamespaceService.CONTENT_MODEL_PREFIX, NamespaceService.CONTENT_MODEL_1_0_URI);
        DictionaryService dictionaryService = mock(DictionaryService.class);
        when(dictionaryService.getProperty(any(QName.class))).thenAnswer(invocation -> {
            PropertyDefinition propertyDefinition = mock(PropertyDefinition.class);
            when(propertyDefinition.getName()).thenReturn(invocation.getArgument(0));
            return propertyDefinition;
        });
        queryBuilder = new AFTSQueryBuilder(namespaceService, dictionaryService, null, mock(SiteService.class),
                mock(EsTypeResolver.class), new UnsupportedFingerprintQueryFactory());
    }

    @Test
    public void shouldRejectUuidAsUnsupported()
    {
        assertUnsupported("FINGERPRINT:" + NODE_ID);
    }

    @Test
    public void shouldRejectUuidWithOverlapAsUnsupported()
    {
        assertUnsupported("FINGERPRINT:" + NODE_ID + "_60");
    }

    @Test
    public void shouldRejectUuidWithOverlapAndProbabilityAsUnsupported()
    {
        assertUnsupported("FINGERPRINT:" + NODE_ID + "_60_80");
    }

    @Test
    public void shouldRejectQuotedNodeReferenceAsUnsupported()
    {
        assertUnsupported("FINGERPRINT:\"" + NODE_REF + "_60\"");
    }

    @Test
    public void shouldRejectMissingNodeIdentifierAsBadRequest()
    {
        assertBadRequest("FINGERPRINT:\"_60\"");
    }

    @Test
    public void shouldRejectOverlapOutOfRangeAsBadRequest()
    {
        assertBadRequest("FINGERPRINT:" + NODE_ID + "_101");
    }

    private void assertUnsupported(String query)
    {
        assertThatThrownBy(() -> queryBuilder.getQuery(searchParameters(query)))
                .as("exception for %s", query)
                .isInstanceOf(UnsupportedSearchFeatureException.class);
    }

    private void assertBadRequest(String query)
    {
        assertThatThrownBy(() -> queryBuilder.getQuery(searchParameters(query)))
                .as("status for %s", query)
                .asInstanceOf(type(QueryParserException.class))
                .extracting(QueryParserException::getHttpStatusCode)
                .isEqualTo(SC_BAD_REQUEST);
    }

    private static SearchParameters searchParameters(String query)
    {
        SearchParameters searchParameters = new SearchParameters();
        searchParameters.setQuery(query);
        return searchParameters;
    }
}
