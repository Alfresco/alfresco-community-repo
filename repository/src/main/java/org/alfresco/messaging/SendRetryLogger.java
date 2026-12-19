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

import jakarta.jms.Destination;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

/**
 * Logs each failed attempt to send a message that will be retried, as one WARN line without a stack trace, so a broker outage shows in the log without flooding it. The failure that ends a send reaches its caller instead.
 */
class SendRetryLogger
{
    private final Log log;

    SendRetryLogger()
    {
        this(LogFactory.getLog(SendRetryLogger.class));
    }

    SendRetryLogger(Log log)
    {
        this.log = log;
    }

    void retrying(Destination destination, int attempt, Throwable failure, long waitMillis)
    {
        log.warn("Failed to send to " + destination + " (attempt " + attempt + "), next attempt in " + waitMillis + " ms: " + failure);
    }
}
