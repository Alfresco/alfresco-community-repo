/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2022 Alfresco Software Limited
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

package org.alfresco.util.log4j;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;

/**
 * A utility class to work with log4j2 Appenders in test mode.
 *
 * @author Aleksandra Onych
 */
public class Log4jAppenderUtil
{
    public static void addAbstractAppenderToLogger(AbstractAppender appender, Logger logger)
    {
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        final Configuration config = ctx.getConfiguration();
        appender.start();
        LoggerConfig loggerConfig = config.getLoggerConfig(logger.getName());
        loggerConfig.addAppender(appender, null, null);
        ctx.updateLoggers();
    }

    /**
     * The messages that the logger of a class logs at a level while an action runs. The level must be enabled for that logger in the test configuration.
     */
    public static List<String> messagesLoggedWhile(Class<?> loggerClass, Level level, Runnable action)
    {
        List<String> messages = new CopyOnWriteArrayList<>();
        AbstractAppender appender = new AbstractAppender("MessagesLoggedBy" + loggerClass.getSimpleName(), null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event)
            {
                if (event.getLevel() == level && loggerClass.getName().equals(event.getLoggerName()))
                {
                    messages.add(event.getMessage().getFormattedMessage());
                }
            }
        };
        Logger logger = LogManager.getLogger(loggerClass);
        addAbstractAppenderToLogger(appender, logger);
        try
        {
            action.run();
        }
        finally
        {
            removeAbstractAppenderFromLogger(appender, logger);
        }
        return messages;
    }

    public static void removeAbstractAppenderFromLogger(AbstractAppender appender, Logger logger)
    {
        final LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        final Configuration config = ctx.getConfiguration();
        appender.stop();
        LoggerConfig loggerConfig = config.getLoggerConfig(logger.getName());
        loggerConfig.removeAppender(appender.getName());
        ctx.updateLoggers();

        appender = null;
    }
}
