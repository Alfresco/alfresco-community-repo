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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.apache.activemq.command.ActiveMQQueue;
import org.junit.Test;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.jms.InvalidDestinationException;
import org.springframework.jms.MessageFormatException;
import org.springframework.jms.UncategorizedJmsException;
import org.springframework.util.backoff.BackOffExecution;
import org.springframework.util.backoff.ExponentialBackOff;

import org.alfresco.error.AlfrescoRuntimeException;

public class SendRetryTemplateFactoryTest
{
    private final RetryPolicy policy = SendRetryTemplateFactory.create(-1, 1000, 60_000, 2).getRetryPolicy();

    @Test
    public void onlyJmsErrorsAreRetried()
    {
        assertTrue(policy.shouldRetry(new UncategorizedJmsException("Broker down in a test")));
        assertFalse(policy.shouldRetry(new IllegalStateException("Not a JMS error")));
        assertFalse(policy.shouldRetry(new EventSenderStoppedException()));
    }

    @Test
    public void jmsErrorsThatFailTheSameWayOnEveryAttemptAreNotRetried()
    {
        assertFalse(policy.shouldRetry(new MessageFormatException(new jakarta.jms.MessageFormatException("A property type JMS has not got"))));
        assertFalse(policy.shouldRetry(new InvalidDestinationException(new jakarta.jms.InvalidDestinationException("A deleted temporary queue"))));
    }

    @Test
    public void configuredValuesSetTheBackOff()
    {
        ExponentialBackOff backOff = (ExponentialBackOff) SendRetryTemplateFactory.create(5, 500, 30_000, 3).getRetryPolicy().getBackOff();

        assertEquals(5, backOff.getMaxAttempts());
        assertEquals(500, backOff.getInitialInterval());
        assertEquals(3.0, backOff.getMultiplier(), 0);
        assertEquals(30_000, backOff.getMaxInterval());
    }

    @Test
    public void minusOneMeansNoLimit()
    {
        assertEquals(Long.MAX_VALUE, ((ExponentialBackOff) policy.getBackOff()).getMaxAttempts());
    }

    @Test
    public void jitterIsAFifthOfTheInitialDelay()
    {
        assertEquals(200, ((ExponentialBackOff) policy.getBackOff()).getJitter());
        assertEquals(100, ((ExponentialBackOff) SendRetryTemplateFactory.create(-1, 500, 1000, 2).getRetryPolicy().getBackOff()).getJitter());
    }

    @Test
    public void sendGivesUpAfterTheConfiguredNumberOfRetries()
    {
        assertEquals("first attempt and 2 retries", 3, attemptsOfASendThatAlwaysFails(SendRetryTemplateFactory.create(2, 1, 1, 1)));
    }

    @Test
    public void zeroMeansOneAttempt()
    {
        assertEquals(1, attemptsOfASendThatAlwaysFails(SendRetryTemplateFactory.create(0, 1, 1, 1)));
    }

    @Test
    public void zeroDelayRetriesAtOnce()
    {
        BackOffExecution waits = SendRetryTemplateFactory.create(3, 0, 60_000, 2).getRetryPolicy().getBackOff().start();

        assertEquals(0, waits.nextBackOff());
        assertEquals(0, waits.nextBackOff());
        assertEquals(0, waits.nextBackOff());
        assertEquals(BackOffExecution.STOP, waits.nextBackOff());
        assertEquals("first attempt and 3 retries", 4, attemptsOfASendThatAlwaysFails(SendRetryTemplateFactory.create(3, 0, 1, 1)));
    }

    @Test
    public void invalidValuesStopStartupNamingTheProperty()
    {
        assertRejected("messaging.send.retry.maxRetries", () -> SendRetryTemplateFactory.create(-2, 1000, 60_000, 2));
        assertRejected("messaging.send.retry.delay", () -> SendRetryTemplateFactory.create(-1, -1, 60_000, 2));
        assertRejected("messaging.send.retry.maxDelay", () -> SendRetryTemplateFactory.create(-1, 1000, 999, 2));
        assertRejected("messaging.send.retry.maxDelay", () -> SendRetryTemplateFactory.create(-1, 0, 0, 2));
        assertRejected("messaging.send.retry.backoffMultiplier", () -> SendRetryTemplateFactory.create(-1, 1000, 60_000, 0.5));
    }

    @Test
    public void singleAttemptTemplateNeverRetries()
    {
        assertEquals(BackOffExecution.STOP, SendRetryTemplateFactory.createSingleAttempt().getRetryPolicy().getBackOff().start().nextBackOff());
    }

    private static int attemptsOfASendThatAlwaysFails(SendRetryTemplate template)
    {
        AtomicInteger attempts = new AtomicInteger();

        assertThrows(UncategorizedJmsException.class, () -> template.execute(new ActiveMQQueue("queue"), () -> {
            attempts.incrementAndGet();
            throw new UncategorizedJmsException("Broker down in a test");
        }));

        return attempts.get();
    }

    private static void assertRejected(String property, Runnable create)
    {
        AlfrescoRuntimeException rejected = assertThrows(AlfrescoRuntimeException.class, create::run);
        assertTrue(rejected.getMessage(), rejected.getMessage().contains(property));
    }
}
