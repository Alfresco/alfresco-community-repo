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
package org.alfresco.messaging;

import java.util.Map;
import java.util.TreeMap;

import org.springframework.beans.factory.InitializingBean;

/**
 * Checks endpoint properties when the repository starts. The Messaging subsystem resolves the endpoints it listens to only when it starts, and a subsystem that fails to start does not stop the repository.
 */
public class MessagingEndpointCheck implements InitializingBean
{
    private final Map<String, String> endpoints;

    /**
     * @param endpoints
     *            endpoint values by property name
     */
    public MessagingEndpointCheck(Map<String, String> endpoints)
    {
        this.endpoints = new TreeMap<>(endpoints);
    }

    @Override
    public void afterPropertiesSet()
    {
        endpoints.forEach((property, endpoint) -> {
            try
            {
                JmsDestinations.resolve(endpoint);
            }
            catch (IllegalArgumentException e)
            {
                throw new IllegalArgumentException(property + ": " + e.getMessage(), e);
            }
        });
    }
}
