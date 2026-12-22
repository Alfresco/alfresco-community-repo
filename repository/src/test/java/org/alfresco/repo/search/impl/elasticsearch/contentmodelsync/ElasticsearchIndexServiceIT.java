/*-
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
package org.alfresco.repo.search.impl.elasticsearch.contentmodelsync;

import static java.util.stream.Collectors.toMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.FINGERPRINT;
import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.FINGERPRINT_VERSION;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.opensearch.client.opensearch._types.mapping.FieldMapping;
import org.opensearch.client.opensearch._types.mapping.Property;
import org.opensearch.client.opensearch.generic.Requests;
import org.opensearch.client.opensearch.generic.Response;
import org.opensearch.client.opensearch.indices.GetFieldMappingRequest;

import org.alfresco.repo.search.impl.elasticsearch.ElasticsearchSpringTest;
import org.alfresco.repo.search.impl.elasticsearch.client.ElasticsearchHttpClientFactory;
import org.alfresco.repo.search.impl.elasticsearch.model.FieldName;

/**
 * Integration tests for {@link ElasticsearchIndexService}.
 */
public class ElasticsearchIndexServiceIT extends ElasticsearchSpringTest
{
    private static final String TEST_INDEX_NAME = "alfresco_test_service";
    private ElasticsearchIndexService toTest;
    private ContentModelSynchronizer contentModelSynchronizer;

    @Before
    public void setUp() throws Exception
    {
        ElasticsearchHttpClientFactory elasticsearchHttpClientFactory = (ElasticsearchHttpClientFactory) spy(
                elasticsearchContext.getBean("elasticsearchHttpClientFactory"));
        when(elasticsearchHttpClientFactory.getIndexName()).thenReturn(TEST_INDEX_NAME);
        toTest = new ElasticsearchIndexService(elasticsearchHttpClientFactory, 2000, 10000);
        FieldMappingBuilder fieldMappingBuilder = (FieldMappingBuilder) elasticsearchContext
                .getBean("search.fieldMappingBuilder");
        contentModelSynchronizer = new ContentModelSynchronizer(fieldMappingBuilder, elasticsearchHttpClientFactory, Locale.ENGLISH.getLanguage(), indexConfigurationInitializer);
        deleteIndex(TEST_INDEX_NAME);
    }

    @After
    public void cleanUp()
    {
        deleteIndex(TEST_INDEX_NAME);
    }

    @Test
    public void shouldIndexNotExists()
    {
        assertFalse(toTest.indexExists());
    }

    @Test
    public void shouldIndexExistsWhenCreated() throws IOException
    {
        toTest.createIndex();
        assertTrue(toTest.indexExists());
    }

    @Test
    public void shouldBasicMappingNotExists() throws IOException
    {
        toTest.createIndex();
        assertFalse(toTest.isMappingLoaded());
    }

    @Test
    public void shouldMappingExistsWhenLoaded() throws IOException
    {
        toTest.createIndex();
        contentModelSynchronizer.loadSupportedAnalyzersOnStartup();
        contentModelSynchronizer.loadBasicIndexMappingsOnStartup();
        assertTrue(toTest.isMappingLoaded());
    }

    @Test
    public void shouldAddNewBasicFieldsToIndexCreatedByEarlierVersion() throws IOException
    {
        // given the fields added to basicFields.json by recent releases
        Map<String, Property.Kind> newFields = Map.of(
                FINGERPRINT, Property.Kind.Keyword,
                FieldName.untokenized(FINGERPRINT), Property.Kind.Alias,
                FINGERPRINT_VERSION, Property.Kind.Keyword);

        // when and then
        assertNewFieldsAddedOnStartup(newFields);
    }

    /**
     * Checks that an index from an earlier release, which lacks the given fields, is reported as not loaded and gets them with the expected kinds on startup. List an alias together with its target. When a release adds fields, add them to this list rather than adding a test: only an index without the most recently added field is reported as not loaded.
     */
    private void assertNewFieldsAddedOnStartup(Map<String, Property.Kind> newFields) throws IOException
    {
        toTest.createIndex();
        contentModelSynchronizer.loadSupportedAnalyzersOnStartup();
        putBasicMappingWithout(newFields.keySet());
        assertThat(mappedKinds(newFields.keySet())).as("Fields mapped before startup").isEmpty();
        assertThat(toTest.isMappingLoaded())
                .as("An index without %s must be reported as not loaded, so that they are added on startup. Is MOST_RECENTLY_ADDED_BASIC_FIELD one of them?", newFields.keySet())
                .isFalse();

        assertThat(contentModelSynchronizer.loadBasicIndexMappingsOnStartup()).isTrue();

        assertThat(toTest.isMappingLoaded()).isTrue();
        assertThat(mappedKinds(newFields.keySet())).containsExactlyInAnyOrderEntriesOf(newFields);
    }

    /** Puts the current basic mapping minus the given fields, as an earlier version would have left it. */
    @SuppressWarnings("unchecked")
    private void putBasicMappingWithout(Collection<String> fields) throws IOException
    {
        Map<String, Object> mapping;
        try (InputStream basicFields = indexConfigurationInitializer.loadConfigurationAsInputStream())
        {
            mapping = new ObjectMapper().readValue(basicFields, new TypeReference<>() {});
        }

        Map<String, Object> properties = (Map<String, Object>) mapping.get("properties");
        fields.forEach(properties::remove);

        try (Response response = client.generic().execute(Requests.builder().method("PUT")
                .endpoint("/" + TEST_INDEX_NAME + "/_mapping").json(new ObjectMapper().writeValueAsString(mapping)).build()))
        {
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    /** The kinds of those given fields that are mapped in the test index. */
    private Map<String, Property.Kind> mappedKinds(Collection<String> fields) throws IOException
    {
        Map<String, FieldMapping> mappings = client.indices()
                .getFieldMapping(new GetFieldMappingRequest.Builder().index(TEST_INDEX_NAME).fields(List.copyOf(fields)).build())
                .result().get(TEST_INDEX_NAME).mappings();
        return mappings.entrySet().stream()
                .collect(toMap(Map.Entry::getKey, entry -> entry.getValue().mapping().values().iterator().next()._kind()));
    }
}
