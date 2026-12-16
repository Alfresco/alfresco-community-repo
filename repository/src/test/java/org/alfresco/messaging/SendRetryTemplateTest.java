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
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.activemq.command.ActiveMQQueue;
import org.apache.commons.logging.Log;
import org.junit.Test;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.jms.JmsException;
import org.springframework.jms.UncategorizedJmsException;

public class SendRetryTemplateTest
{
    private static final ActiveMQQueue QUEUE = new ActiveMQQueue("queue");
    private static final long DELAY_MS = 20;
    private static final long TIMEOUT_MS = 5000;

    private final SendRetryLogger retryLogger = mock(SendRetryLogger.class);
    private final SendRetryTemplate unlimited = new SendRetryTemplate(retries(Long.MAX_VALUE), retryLogger);

    @Test(timeout = TIMEOUT_MS)
    public void attemptThatSucceedsRunsOnce()
    {
        AtomicInteger attempts = new AtomicInteger();

        unlimited.execute(QUEUE, attempts::incrementAndGet);

        assertEquals(1, attempts.get());
        verifyNoInteractions(retryLogger);
    }

    @Test(timeout = TIMEOUT_MS)
    public void retryableFailureIsRetriedUntilTheAttemptSucceedsAndEachRetryIsLogged()
    {
        UncategorizedJmsException first = brokerDown();
        UncategorizedJmsException second = brokerDown();

        unlimited.execute(QUEUE, failing(first, second));

        verify(retryLogger).retrying(QUEUE, 1, first, DELAY_MS);
        verify(retryLogger).retrying(QUEUE, 2, second, DELAY_MS);
        verifyNoMoreInteractions(retryLogger);
    }

    @Test(timeout = TIMEOUT_MS)
    public void attemptsAreSeparatedByTheBackOff()
    {
        long start = System.nanoTime();

        unlimited.execute(QUEUE, failing(brokerDown(), brokerDown()));

        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertTrue("took " + elapsedMs + " ms", elapsedMs >= 2 * DELAY_MS);
    }

    @Test(timeout = TIMEOUT_MS)
    public void failureThePolicyDoesNotRetryIsThrownAtOnceAndNotLogged()
    {
        IllegalStateException notJms = new IllegalStateException("Not a JMS error");
        AtomicInteger attempts = new AtomicInteger();

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> unlimited.execute(QUEUE, () -> {
            attempts.incrementAndGet();
            throw notJms;
        }));

        assertSame(notJms, thrown);
        assertEquals(1, attempts.get());
        verifyNoInteractions(retryLogger);
    }

    @Test(timeout = TIMEOUT_MS)
    public void errorThePolicyDoesNotRetryIsThrownAtOnceUnchanged()
    {
        NoClassDefFoundError error = new NoClassDefFoundError("A class missing in a test");

        assertSame(error, assertThrows(NoClassDefFoundError.class, () -> unlimited.execute(QUEUE, failing(error, null))));
        verifyNoInteractions(retryLogger);
    }

    @Test(timeout = TIMEOUT_MS)
    public void errorThePolicyRetriesIsRetried()
    {
        SendRetryTemplate retryingErrors = new SendRetryTemplate(RetryPolicy.builder().includes(NoClassDefFoundError.class).maxRetries(1).delay(Duration.ofMillis(DELAY_MS)).build(), retryLogger);
        NoClassDefFoundError error = new NoClassDefFoundError("A class missing in a test");

        retryingErrors.execute(QUEUE, failing(error, null));

        verify(retryLogger).retrying(QUEUE, 1, error, DELAY_MS);
    }

    @Test(timeout = TIMEOUT_MS)
    public void whenTheRetriesRunOutTheLastFailureIsThrown()
    {
        SendRetryTemplate twoRetries = new SendRetryTemplate(retries(2), retryLogger);
        UncategorizedJmsException first = brokerDown();
        UncategorizedJmsException second = brokerDown();
        UncategorizedJmsException last = brokerDown();

        UncategorizedJmsException thrown = assertThrows(UncategorizedJmsException.class, () -> twoRetries.execute(QUEUE, failing(first, second, last, null)));

        assertSame(last, thrown);
        verify(retryLogger).retrying(QUEUE, 1, first, DELAY_MS);
        verify(retryLogger).retrying(QUEUE, 2, second, DELAY_MS);
        verifyNoMoreInteractions(retryLogger);
    }

    @Test(timeout = TIMEOUT_MS)
    public void singleAttemptPolicyRunsOnceAndLogsNothing()
    {
        SendRetryTemplate singleAttempt = new SendRetryTemplate(RetryPolicy.withMaxRetries(0), retryLogger);
        UncategorizedJmsException failure = brokerDown();

        assertSame(failure, assertThrows(UncategorizedJmsException.class, () -> singleAttempt.execute(QUEUE, failing(failure, null))));
        verifyNoInteractions(retryLogger);
    }

    @Test(timeout = TIMEOUT_MS)
    public void interruptWhileWaitingEndsTheRetriesWithTheLastFailureAndKeepsTheFlag() throws Exception
    {
        UncategorizedJmsException failure = brokerDown();
        SendRetryTemplate slow = new SendRetryTemplate(RetryPolicy.builder().includes(JmsException.class).maxRetries(Long.MAX_VALUE).delay(Duration.ofSeconds(60)).build(), retryLogger);
        AtomicReference<RuntimeException> thrown = new AtomicReference<>();
        AtomicBoolean interruptedAfterwards = new AtomicBoolean();
        AtomicInteger attempts = new AtomicInteger();
        Runnable alwaysFailing = () -> {
            attempts.incrementAndGet();
            throw failure;
        };
        Thread sending = new Thread(() -> {
            try
            {
                slow.execute(QUEUE, alwaysFailing);
            }
            catch (RuntimeException e)
            {
                thrown.set(e);
            }
            interruptedAfterwards.set(Thread.currentThread().isInterrupted());
        });
        sending.start();
        while (attempts.get() == 0)
        {
            Thread.sleep(10);
        }
        Thread.sleep(100);

        sending.interrupt();
        sending.join(TIMEOUT_MS);

        assertFalse("Still waiting", sending.isAlive());
        assertSame(failure, thrown.get());
        assertTrue("Interrupt flag lost", interruptedAfterwards.get());
        assertEquals(1, attempts.get());
    }

    @Test(timeout = TIMEOUT_MS)
    public void threadInterruptedBeforehandMakesOneAttempt()
    {
        UncategorizedJmsException failure = brokerDown();
        AtomicInteger attempts = new AtomicInteger();
        Thread.currentThread().interrupt();
        try
        {
            assertSame(failure, assertThrows(UncategorizedJmsException.class, () -> unlimited.execute(QUEUE, () -> {
                attempts.incrementAndGet();
                throw failure;
            })));
            assertTrue("Interrupt flag lost", Thread.currentThread().isInterrupted());
        }
        finally
        {
            Thread.interrupted();
        }
        assertEquals(1, attempts.get());
    }

    @Test(timeout = TIMEOUT_MS)
    public void interruptStillEndsRetriesThatDoNotWait()
    {
        SendRetryTemplate noWait = new SendRetryTemplate(RetryPolicy.builder().includes(JmsException.class).maxRetries(Long.MAX_VALUE).delay(Duration.ZERO).build(), retryLogger);
        UncategorizedJmsException failure = brokerDown();
        AtomicInteger attempts = new AtomicInteger();
        Thread.currentThread().interrupt();
        try
        {
            assertSame(failure, assertThrows(UncategorizedJmsException.class, () -> noWait.execute(QUEUE, () -> {
                attempts.incrementAndGet();
                throw failure;
            })));
            assertTrue("Interrupt flag lost", Thread.currentThread().isInterrupted());
        }
        finally
        {
            Thread.interrupted();
        }
        assertEquals(1, attempts.get());
        verify(retryLogger).retrying(QUEUE, 1, failure, 0);
    }

    @Test(timeout = TIMEOUT_MS)
    public void anAttemptThatKeepsFailingKeepsOnlyItsLatestFailure()
    {
        // A mocked SendRetryLogger would keep every failure it was given
        SendRetryTemplate template = new SendRetryTemplate(retries(Long.MAX_VALUE), new SendRetryLogger(mock(Log.class)));
        List<WeakReference<JmsException>> failures = new ArrayList<>();
        long[] earlierFailuresStillHeld = new long[1];

        template.execute(QUEUE, () -> {
            if (failures.size() == 50)
            {
                earlierFailuresStillHeld[0] = countHeldAfterGc(failures.subList(0, 49));
                return;
            }
            JmsException failure = brokerDown();
            failures.add(new WeakReference<>(failure));
            throw failure;
        });

        assertEquals("earlier failures still held while retrying", 0, earlierFailuresStillHeld[0]);
    }

    private static RetryPolicy retries(long maxRetries)
    {
        return RetryPolicy.builder()
                .includes(JmsException.class)
                .maxRetries(maxRetries)
                .delay(Duration.ofMillis(DELAY_MS))
                .build();
    }

    /** Fails with each given failure in turn, then succeeds; a null entry means success. */
    private static Runnable failing(Throwable... failures)
    {
        AtomicInteger attempt = new AtomicInteger();
        return () -> {
            int index = attempt.getAndIncrement();
            Throwable failure = index < failures.length ? failures[index] : null;
            if (failure instanceof RuntimeException runtimeException)
            {
                throw runtimeException;
            }
            if (failure instanceof Error error)
            {
                throw error;
            }
        };
    }

    // Whether the failures can be garbage collected is what the test checks
    @SuppressWarnings("PMD.DoNotCallGarbageCollectionExplicitly")
    private static long countHeldAfterGc(List<WeakReference<JmsException>> failures)
    {
        for (int i = 0; i < 10 && failures.stream().anyMatch(failure -> failure.get() != null); i++)
        {
            System.gc();
            try
            {
                Thread.sleep(50);
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                return -1;
            }
        }
        return failures.stream().filter(failure -> failure.get() != null).count();
    }

    private static UncategorizedJmsException brokerDown()
    {
        return new UncategorizedJmsException("Broker down in a test");
    }
}
