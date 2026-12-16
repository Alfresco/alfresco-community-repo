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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.commons.logging.Log;
import org.junit.Test;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryState;
import org.springframework.core.retry.Retryable;
import org.springframework.jms.UncategorizedJmsException;

public class SendRetryLoggerTest
{
    private final Log log = mock(Log.class);
    private final SendRetryLogger logger = new SendRetryLogger(log);
    private final Retryable<?> retryable = mock(Retryable.class);
    private final RetryState state = mock(RetryState.class);

    @Test
    public void failedAttemptIsLoggedAsOneWarnLine()
    {
        UncategorizedJmsException failure = new UncategorizedJmsException("Broker down in a test");
        when(retryable.getName()).thenReturn("send to queue://queue");
        when(state.isSuccessful()).thenReturn(false);
        when(state.getRetryCount()).thenReturn(2);
        when(state.getLastException()).thenReturn(failure);

        logger.onRetryableExecution(mock(RetryPolicy.class), retryable, state);

        verify(log).warn("Failed to send to queue://queue (attempt 3): " + failure);
    }

    @Test
    public void successIsNotLogged()
    {
        when(state.isSuccessful()).thenReturn(true);

        logger.onRetryableExecution(mock(RetryPolicy.class), retryable, state);

        verifyNoInteractions(log);
    }
}
