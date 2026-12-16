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
package org.alfresco.repo.workflow;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import org.alfresco.service.namespace.NamespaceException;
import org.alfresco.service.namespace.NamespacePrefixResolver;
import org.alfresco.service.namespace.NamespaceService;
import org.alfresco.service.namespace.QName;

/**
 * Unit tests of the cache of the workflow name to QName conversion.
 */
public class WorkflowQNameConverterTest
{
    private static final String TEST_PREFIX = "testwf";
    private static final String TEST_URI = "http://www.example.org/model/workflow/1.0";
    private static final String START_TASK = "testwf:submitReviewTask";
    private static final QName START_TASK_QNAME = QName.createQName(TEST_URI, "submitReviewTask");

    @Test
    public void testUnresolvedPrefixFallsBackToTheDefaultNamespace()
    {
        WorkflowQNameConverter converter = new WorkflowQNameConverter(new MapPrefixResolver());

        assertEquals(QName.createQName(NamespaceService.DEFAULT_URI, START_TASK), converter.mapNameToQName(START_TASK));
    }

    @Test
    public void testUnresolvedPrefixIsNotCached()
    {
        MapPrefixResolver prefixResolver = new MapPrefixResolver();
        WorkflowQNameConverter converter = new WorkflowQNameConverter(prefixResolver);

        converter.mapNameToQName(START_TASK);
        prefixResolver.uris.put(TEST_PREFIX, TEST_URI);

        assertEquals(START_TASK_QNAME, converter.mapNameToQName(START_TASK));
    }

    @Test
    public void testResolvedNameIsCached()
    {
        MapPrefixResolver prefixResolver = new MapPrefixResolver();
        prefixResolver.uris.put(TEST_PREFIX, TEST_URI);
        WorkflowQNameConverter converter = new WorkflowQNameConverter(prefixResolver);

        converter.mapNameToQName(START_TASK);
        prefixResolver.uris.clear();

        assertEquals(START_TASK_QNAME, converter.mapNameToQName(START_TASK));
    }

    @Test
    public void testUnderscoreNameIsResolved()
    {
        MapPrefixResolver prefixResolver = new MapPrefixResolver();
        prefixResolver.uris.put(TEST_PREFIX, TEST_URI);

        assertEquals(QName.createQName(TEST_URI, "reviewer"), WorkflowQNameConverter.convertNameToQName("testwf_reviewer", prefixResolver));
    }

    @Test
    public void testStaticConversionKeepsTheDefaultNamespaceFallback()
    {
        assertEquals(QName.createQName(NamespaceService.DEFAULT_URI, "testwf_reviewer"),
                WorkflowQNameConverter.convertNameToQName("testwf_reviewer", new MapPrefixResolver()));
    }

    private static class MapPrefixResolver implements NamespacePrefixResolver
    {
        private final Map<String, String> uris = new HashMap<>();

        @Override
        public String getNamespaceURI(String prefix)
        {
            String uri = uris.get(prefix);
            if (uri == null)
            {
                throw new NamespaceException("Namespace prefix " + prefix + " is not mapped to a namespace URI");
            }
            return uri;
        }

        @Override
        public Collection<String> getPrefixes(String namespaceURI)
        {
            List<String> prefixes = new ArrayList<>();
            for (Map.Entry<String, String> entry : uris.entrySet())
            {
                if (entry.getValue().equals(namespaceURI))
                {
                    prefixes.add(entry.getKey());
                }
            }
            return prefixes;
        }

        @Override
        public Collection<String> getPrefixes()
        {
            return uris.keySet();
        }

        @Override
        public Collection<String> getURIs()
        {
            return uris.values();
        }
    }
}
