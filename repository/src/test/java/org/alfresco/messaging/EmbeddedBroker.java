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

import java.io.IOException;
import java.net.ServerSocket;

import org.apache.activemq.broker.BrokerPlugin;
import org.apache.activemq.broker.BrokerService;
import org.apache.activemq.command.ActiveMQQueue;

/**
 * A non-persistent ActiveMQ broker in the test JVM, on a free port, for tests that start it late or stop it.
 */
final class EmbeddedBroker implements AutoCloseable
{
    private final String url = "tcp://localhost:" + freePort();
    private BrokerService broker;

    String url()
    {
        return url;
    }

    String failoverUrl()
    {
        return "failover:(" + url + ")?timeout=3000";
    }

    void start(BrokerPlugin... plugins) throws Exception
    {
        broker = new BrokerService();
        broker.setBrokerName("embedded-test-broker");
        broker.setPersistent(false);
        broker.setUseJmx(false);
        broker.setPlugins(plugins);
        broker.addConnector(url);
        broker.start();
        broker.waitUntilStarted();
    }

    int consumerCount(String queue) throws Exception
    {
        return broker.getDestination(new ActiveMQQueue(queue)).getConsumers().size();
    }

    @Override
    public void close() throws Exception
    {
        if (broker != null)
        {
            broker.stop();
            broker.waitUntilStopped();
            broker = null;
        }
    }

    private static int freePort()
    {
        try (ServerSocket socket = new ServerSocket(0))
        {
            return socket.getLocalPort();
        }
        catch (IOException e)
        {
            throw new IllegalStateException(e);
        }
    }
}
