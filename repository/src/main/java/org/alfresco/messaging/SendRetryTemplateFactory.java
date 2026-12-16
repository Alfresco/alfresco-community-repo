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
import org.springframework.core.retry.RetryTemplate;
import org.springframework.jms.JmsException;

import org.alfresco.error.AlfrescoRuntimeException;

/**
 * Creates the {@link RetryTemplate} for sending messages, from the {@code messaging.send.retry.*} properties. A send that fails with a {@link JmsException} is retried; any other failure ends the retries. Each wait grows from the initial delay by the multiplier up to the maximum delay, and varies randomly by up to a fifth without leaving those bounds, so the retries of many threads spread out. {@link SendRetryLogger} logs each failed attempt.
 */
public final class SendRetryTemplateFactory
{
    private static final String PROPERTY_PREFIX = "messaging.send.retry.";
    private static final long NO_LIMIT = -1;
    private static final long JITTER_DIVISOR = 5;

    private SendRetryTemplateFactory()
    {}

    /**
     * @param maxAttempts
     *            retries after the first attempt; -1 for no limit
     * @param initialDelay
     *            wait before the first retry, in milliseconds
     * @param maxDelay
     *            longest wait between retries, in milliseconds
     * @param backoffMultiplier
     *            factor by which each wait grows
     * @throws AlfrescoRuntimeException
     *             if a value is out of range
     */
    public static RetryTemplate create(long maxAttempts, long initialDelay, long maxDelay, double backoffMultiplier)
    {
        check(maxAttempts >= NO_LIMIT, "maxAttempts", "must be -1 (no limit) or at least 0", maxAttempts);
        check(initialDelay >= 1, "initialDelay", "must be at least 1", initialDelay);
        check(maxDelay >= initialDelay, "maxDelay", "must be at least " + PROPERTY_PREFIX + "initialDelay (" + initialDelay + ")", maxDelay);
        check(backoffMultiplier >= 1, "backoffMultiplier", "must be at least 1", backoffMultiplier);
        RetryPolicy policy = RetryPolicy.builder()
                .includes(JmsException.class)
                .maxRetries(maxAttempts == NO_LIMIT ? Long.MAX_VALUE : maxAttempts)
                .delay(Duration.ofMillis(initialDelay))
                .multiplier(backoffMultiplier)
                .maxDelay(Duration.ofMillis(maxDelay))
                .jitter(Duration.ofMillis(initialDelay / JITTER_DIVISOR))
                .build();
        RetryTemplate template = new RetryTemplate(policy);
        template.setRetryListener(new SendRetryLogger());
        return template;
    }

    /**
     * Creates a template that makes one attempt and never retries, for callers that keep a message that was not sent and try again themselves. The caller logs the failure.
     */
    public static RetryTemplate createSingleAttempt()
    {
        return new RetryTemplate(RetryPolicy.withMaxRetries(0));
    }

    private static void check(boolean valid, String property, String rule, Object value)
    {
        if (!valid)
        {
            throw new AlfrescoRuntimeException(PROPERTY_PREFIX + property + " " + rule + ", but is " + value);
        }
    }
}
