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

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Map;

import org.junit.Test;

public class MessagingEndpointCheckTest
{
    @Test
    public void validEndpointsPass()
    {
        new MessagingEndpointCheck(Map.of(
                "acs.repo.rendition.events.endpoint", "jms:acs-repo-rendition-events?jmsMessageType=Text",
                "acs.repo.transform.request.endpoint", "jms:acs-repo-transform-request?jmsMessageType=Text&concurrentConsumers=3")).afterPropertiesSet();
    }

    @Test
    public void anInvalidEndpointIsReportedWithItsProperty()
    {
        MessagingEndpointCheck check = new MessagingEndpointCheck(Map.of(
                "acs.repo.rendition.events.endpoint", "jms:acs-repo-rendition-events?jmsMessageType=Text",
                "acs.repo.transform.request.endpoint", "jms:acs-repo-transform-request?concurrentConsumer=3"));

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, check::afterPropertiesSet);

        assertTrue(failure.getMessage(), failure.getMessage().startsWith("acs.repo.transform.request.endpoint: "));
        assertTrue(failure.getMessage(), failure.getMessage().contains("'concurrentConsumer=3'"));
    }
}
