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

import org.springframework.core.retry.RetryPolicy;
import org.springframework.util.backoff.BackOffExecution;

/**
 * Runs an attempt to send until it succeeds, waiting between attempts as a {@link RetryPolicy} says, like Spring's {@code RetryTemplate}. Unlike it, it keeps only the latest failure: {@code RetryTemplate} keeps every one until the attempts end, about 9 KB each on a request thread, so a send failing for a day could hold megabytes. {@link SendRetryLogger} logs each attempt that will be retried.
 */
public final class SendRetryTemplate
{
    private final RetryPolicy retryPolicy;
    private final SendRetryLogger retryLogger;

    /**
     * @param retryPolicy
     *            its {@link RetryPolicy#shouldRetry(Throwable)} and back-off are used, not its timeout
     */
    public SendRetryTemplate(RetryPolicy retryPolicy)
    {
        this(retryPolicy, new SendRetryLogger());
    }

    SendRetryTemplate(RetryPolicy retryPolicy, SendRetryLogger retryLogger)
    {
        this.retryPolicy = retryPolicy;
        this.retryLogger = retryLogger;
    }

    public RetryPolicy getRetryPolicy()
    {
        return retryPolicy;
    }

    /**
     * @param destination
     *            where the attempt sends, for the log Every failure goes to the policy, {@link Error}s too, as in Spring's {@code RetryTemplate}; the attempt cannot throw a checked exception.
     *
     * @throws RuntimeException
     *             or {@link Error}, the last failure: one that the policy does not retry, or the last one when the retries run out or the thread is interrupted while waiting to retry, in which case the interrupt flag stays set
     */
    public void execute(Destination destination, Runnable attempt)
    {
        BackOffExecution backOff = retryPolicy.getBackOff().start();
        for (int attemptNumber = 1;; attemptNumber++)
        {
            try
            {
                attempt.run();
                return;
            }
            catch (Throwable failure)
            {
                long wait = retryPolicy.shouldRetry(failure) ? backOff.nextBackOff() : BackOffExecution.STOP;
                if (wait == BackOffExecution.STOP)
                {
                    throw failure;
                }
                retryLogger.retrying(destination, attemptNumber, failure, wait);
                if (!waitToRetry(wait))
                {
                    throw failure;
                }
            }
        }
    }

    private static boolean waitToRetry(long millis)
    {
        try
        {
            Thread.sleep(millis);
            return true;
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
