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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.apache.activemq.command.ActiveMQQueue;
import org.apache.commons.logging.Log;
import org.junit.Test;
import org.springframework.jms.UncategorizedJmsException;

public class SendRetryLoggerTest
{
    @Test
    public void attemptToBeRetriedIsLoggedAsOneWarnLine()
    {
        Log log = mock(Log.class);
        UncategorizedJmsException failure = new UncategorizedJmsException("Broker down in a test");

        new SendRetryLogger(log).retrying(new ActiveMQQueue("queue"), 3, failure, 4000);

        verify(log).warn("Failed to send to queue://queue (attempt 3), next attempt in 4000 ms: " + failure);
    }
}
