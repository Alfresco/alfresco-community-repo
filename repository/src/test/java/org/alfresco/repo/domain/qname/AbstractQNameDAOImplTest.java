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
package org.alfresco.repo.domain.qname;

import static org.junit.Assert.assertEquals;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;

import org.alfresco.repo.cache.SimpleCache;
import org.alfresco.service.namespace.QName;

/**
 * Lookups of namespaces and QNames on a database whose collation ignores the case (MySQL and MariaDB {@code *_ci}, SQL Server default) must not cache the requested case as the value of the stored id.
 */
public class AbstractQNameDAOImplTest
{
    private static final String TEST_URI = "http://www.example.org/model/test/1.0";
    private static final QName STORED_QNAME = QName.createQName(TEST_URI, "documentType");
    private static final QName WRONG_CASE_QNAME = QName.createQName(TEST_URI, "documenttype");

    private CaseInsensitiveQNameDAO qnameDAO;

    @Before
    public void setUp()
    {
        qnameDAO = new CaseInsensitiveQNameDAO();
        qnameDAO.setNamespaceCache(new MapCache<>());
        qnameDAO.setQnameCache(new MapCache<>());
    }

    @Test
    public void testWrongCaseLookupReturnsTheStoredQName()
    {
        qnameDAO.getOrCreateQName(STORED_QNAME);

        assertEquals(STORED_QNAME, qnameDAO.getQName(WRONG_CASE_QNAME).getSecond());
    }

    @Test
    public void testWrongCaseLookupDoesNotChangeTheCachedQNameOfTheId()
    {
        Long id = qnameDAO.getOrCreateQName(STORED_QNAME).getFirst();

        qnameDAO.getQName(WRONG_CASE_QNAME);

        assertEquals(STORED_QNAME, qnameDAO.getQName(id).getSecond());
    }

    @Test
    public void testWrongCaseNamespaceLookupDoesNotChangeTheCachedUriOfTheId()
    {
        Long id = qnameDAO.getOrCreateNamespace(TEST_URI).getFirst();

        qnameDAO.getNamespace(TEST_URI.toUpperCase(Locale.ROOT));

        assertEquals(TEST_URI, qnameDAO.getNamespace(id).getSecond());
    }

    @Test
    public void testExactLookupFindsTheStoredQName()
    {
        Long id = qnameDAO.getOrCreateQName(STORED_QNAME).getFirst();

        assertEquals(id, qnameDAO.getQName(STORED_QNAME).getFirst());
    }

    /**
     * In-memory DAO matching names regardless of their case, as a case-insensitive database collation does.
     */
    private static class CaseInsensitiveQNameDAO extends AbstractQNameDAOImpl
    {
        private final List<NamespaceEntity> namespaces = new ArrayList<>();
        private final List<QNameEntity> qnames = new ArrayList<>();

        @Override
        protected NamespaceEntity findNamespaceEntityById(Long id)
        {
            for (NamespaceEntity entity : namespaces)
            {
                if (entity.getId().equals(id))
                {
                    return entity;
                }
            }
            return null;
        }

        @Override
        protected NamespaceEntity findNamespaceEntityByUri(String uri)
        {
            for (NamespaceEntity entity : namespaces)
            {
                if (entity.getUriSafe().equalsIgnoreCase(uri))
                {
                    return entity;
                }
            }
            return null;
        }

        @Override
        protected NamespaceEntity createNamespaceEntity(String uri)
        {
            NamespaceEntity entity = new NamespaceEntity();
            entity.setId((long) namespaces.size() + 1);
            entity.setUriSafe(uri);
            namespaces.add(entity);
            return entity;
        }

        @Override
        protected int updateNamespaceEntity(NamespaceEntity entity, String uri)
        {
            entity.setUriSafe(uri);
            return 1;
        }

        @Override
        protected QNameEntity findQNameEntityById(Long id)
        {
            for (QNameEntity entity : qnames)
            {
                if (entity.getId().equals(id))
                {
                    return entity;
                }
            }
            return null;
        }

        @Override
        protected QNameEntity findQNameEntityByNamespaceAndLocalName(Long nsId, String localName)
        {
            for (QNameEntity entity : qnames)
            {
                if (entity.getNamespaceId().equals(nsId) && entity.getLocalNameSafe().equalsIgnoreCase(localName))
                {
                    return entity;
                }
            }
            return null;
        }

        @Override
        protected QNameEntity createQNameEntity(Long nsId, String localName)
        {
            QNameEntity entity = new QNameEntity();
            entity.setId((long) qnames.size() + 1);
            entity.setNamespaceId(nsId);
            entity.setLocalNameSafe(localName);
            qnames.add(entity);
            return entity;
        }

        @Override
        protected int updateQNameEntity(QNameEntity entity, Long nsId, String localName)
        {
            entity.setNamespaceId(nsId);
            entity.setLocalNameSafe(localName);
            return 1;
        }

        @Override
        protected int deleteQNameEntity(QNameEntity entity)
        {
            return qnames.remove(entity) ? 1 : 0;
        }
    }

    /**
     * Map backed stand-in for the shared cache.
     */
    private static class MapCache<K extends Serializable, V> implements SimpleCache<K, V>
    {
        private final Map<K, V> values = new HashMap<>();

        @Override
        public boolean contains(K key)
        {
            return values.containsKey(key);
        }

        @Override
        public Collection<K> getKeys()
        {
            return values.keySet();
        }

        @Override
        public V get(K key)
        {
            return values.get(key);
        }

        @Override
        public void put(K key, V value)
        {
            values.put(key, value);
        }

        @Override
        public void remove(K key)
        {
            values.remove(key);
        }

        @Override
        public void clear()
        {
            values.clear();
        }
    }
}
