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

import java.time.Duration;

import org.springframework.core.retry.RetryPolicy;
import org.springframework.jms.InvalidDestinationException;
import org.springframework.jms.JmsException;
import org.springframework.jms.MessageFormatException;

import org.alfresco.error.AlfrescoRuntimeException;

/**
 * Creates the {@link SendRetryTemplate} for sending messages, from the {@code messaging.send.retry.*} properties. A send that fails with a {@link JmsException} is retried, except when it would fail the same way on every attempt: a message property JMS cannot carry ({@link MessageFormatException}) or a destination that cannot be sent to ({@link InvalidDestinationException}). Any other failure ends the retries. The first wait is the delay; each later one grows from it by the multiplier up to the maximum delay, and varies randomly by up to a fifth without leaving those bounds, so the retries of many threads spread out. A delay of 0 retries at once, every time.
 */
public final class SendRetryTemplateFactory
{
    private static final String PROPERTY_PREFIX = "messaging.send.retry.";
    private static final long NO_LIMIT = -1;
    private static final long JITTER_DIVISOR = 5;

    private SendRetryTemplateFactory()
    {}

    /**
     * @param maxRetries
     *            retries after the first attempt; -1 for no limit
     * @param delay
     *            wait before the first retry, in milliseconds, from which the later waits grow; 0 for no wait
     * @param maxDelay
     *            longest wait between retries, in milliseconds
     * @param backoffMultiplier
     *            factor by which each wait grows
     * @throws AlfrescoRuntimeException
     *             if a value is out of range
     */
    public static SendRetryTemplate create(long maxRetries, long delay, long maxDelay, double backoffMultiplier)
    {
        check(maxRetries >= NO_LIMIT, "maxRetries", "must be -1 (no limit) or at least 0", maxRetries);
        check(delay >= 0, "delay", "must be at least 0", delay);
        check(maxDelay >= 1, "maxDelay", "must be at least 1", maxDelay);
        check(maxDelay >= delay, "maxDelay", "must be at least " + PROPERTY_PREFIX + "delay (" + delay + ")", maxDelay);
        check(backoffMultiplier >= 1, "backoffMultiplier", "must be at least 1", backoffMultiplier);
        RetryPolicy policy = RetryPolicy.builder()
                .includes(JmsException.class)
                .excludes(MessageFormatException.class, InvalidDestinationException.class)
                .maxRetries(maxRetries == NO_LIMIT ? Long.MAX_VALUE : maxRetries)
                .delay(Duration.ofMillis(delay))
                .multiplier(backoffMultiplier)
                .maxDelay(Duration.ofMillis(maxDelay))
                .jitter(Duration.ofMillis(delay / JITTER_DIVISOR))
                .build();
        return new SendRetryTemplate(policy);
    }

    /**
     * Creates a template that makes one attempt and never retries, for callers that keep a message that was not sent and try again themselves. The caller logs the failure.
     */
    public static SendRetryTemplate createSingleAttempt()
    {
        return new SendRetryTemplate(RetryPolicy.withMaxRetries(0));
    }

    private static void check(boolean valid, String property, String rule, Object value)
    {
        if (!valid)
        {
            throw new AlfrescoRuntimeException(PROPERTY_PREFIX + property + " " + rule + ", but is " + value);
        }
    }
}
