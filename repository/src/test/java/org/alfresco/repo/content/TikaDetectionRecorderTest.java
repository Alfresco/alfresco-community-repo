/*
 * #%L
 * Alfresco Repository
 * %%
 * Copyright (C) 2005 - 2026 Alfresco Software Limited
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
package org.alfresco.repo.content;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.springframework.extensions.config.source.UrlConfigSource;
import org.springframework.extensions.config.xml.XMLConfigService;

import org.alfresco.encoding.GuessEncodingCharsetFinder;
import org.alfresco.encoding.TikaCharsetFinder;
import org.alfresco.repo.content.encoding.ContentCharsetFinder;
import org.alfresco.repo.content.filestore.FileContentReader;
import org.alfresco.util.testing.category.DebugTests;

/**
 * ACS-13746 Tika 4 PoC: records what the Repository's Tika-based detection returns for every file in {@code quick/}, so the results of two Tika versions can be compared.
 * <p>
 * Not part of any test suite. Run it on demand:
 *
 * <pre>
 * mvn -pl repository test -Dtest=TikaDetectionRecorderTest
 * </pre>
 *
 * The CSV is written to {@code repository/target/tika-detection.csv} (override with {@code -Dtika.detection.output=...}).
 * <p>
 * The {@link MimetypeMap} is wired as in {@code content-services-context.xml}.
 */
@Category(DebugTests.class)
public class TikaDetectionRecorderTest
{
    private static final Log LOG = LogFactory.getLog(TikaDetectionRecorderTest.class);
    private static final String OUTPUT_PROPERTY = "tika.detection.output";
    private static final String DEFAULT_OUTPUT = "tika-detection.csv";
    private static final String HEADER = "file,guessWithName,guessContentOnly,strictCheck,charset,tikaCharset";

    private static MimetypeMap mimetypeMap;
    private static ContentCharsetFinder charsetFinder;
    private static TikaCharsetFinder tikaCharsetFinder;

    @BeforeClass
    public static void setUpClass() throws Exception
    {
        UrlConfigSource configSource = new UrlConfigSource(List.of(
                "classpath:alfresco/mimetype/mimetype-map.xml",
                "classpath:alfresco/mimetype/mimetype-map-openoffice.xml"));
        configSource.afterPropertiesSet();
        XMLConfigService configService = new XMLConfigService(configSource);
        configService.init();

        tikaCharsetFinder = new TikaCharsetFinder();
        charsetFinder = new ContentCharsetFinder();
        charsetFinder.setDefaultCharset("UTF-8");
        charsetFinder.setCharactersetFinders(List.of(new GuessEncodingCharsetFinder(), new TikaCharsetFinder()));

        mimetypeMap = new MimetypeMap();
        mimetypeMap.setConfigService(configService);
        mimetypeMap.setContentCharsetFinder(charsetFinder);
        mimetypeMap.setJsonObjectMapper(new ObjectMapper());
        mimetypeMap.init();
        charsetFinder.setMimetypeService(mimetypeMap);
    }

    @Test
    public void recordDetectionResults() throws Exception
    {
        URL quickDir = getClass().getClassLoader().getResource("quick");
        File[] files = new File(quickDir.toURI()).listFiles(f -> f.isFile() && !f.getName().endsWith(".json"));
        Arrays.sort(files);

        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        for (File file : files)
        {
            String guessWithName = value(() -> guess(file.getName(), file));
            lines.add(String.join(",",
                    file.getName(),
                    quote(guessWithName),
                    quote(value(() -> guess(null, file))),
                    quote(value(() -> strictCheck(file, guessWithName))),
                    quote(value(() -> charset(file, guessWithName))),
                    quote(value(() -> tikaCharset(file)))));
        }

        Path output = System.getProperty(OUTPUT_PROPERTY) != null
                ? Paths.get(System.getProperty(OUTPUT_PROPERTY))
                : Paths.get(quickDir.toURI()).getParent().getParent().resolve(DEFAULT_OUTPUT);
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.write(output, lines, StandardCharsets.UTF_8);
        LOG.info("Recorded " + files.length + " files to " + output.toAbsolutePath());
    }

    private static String guess(String filename, File file) throws Exception
    {
        try (InputStream is = new BufferedInputStream(Files.newInputStream(file.toPath())))
        {
            return mimetypeMap.guessMimetype(filename, is);
        }
    }

    private static String strictCheck(File file, String claimedMimetype)
    {
        FileContentReader reader = new FileContentReader(file);
        reader.setMimetype(claimedMimetype);
        String actual = mimetypeMap.getMimetypeIfNotMatches(reader);
        return actual == null ? "matches" : actual;
    }

    private static String charset(File file, String mimetype) throws Exception
    {
        try (InputStream is = new BufferedInputStream(Files.newInputStream(file.toPath())))
        {
            return name(charsetFinder.getCharset(is, mimetype));
        }
    }

    private static String tikaCharset(File file) throws Exception
    {
        try (InputStream is = new BufferedInputStream(Files.newInputStream(file.toPath())))
        {
            return name(tikaCharsetFinder.detectCharset(is));
        }
    }

    private static String name(Charset charset)
    {
        return charset == null ? "none" : charset.name();
    }

    private static String value(Detection detection)
    {
        try
        {
            return detection.run();
        }
        catch (Throwable e)
        {
            return "ERROR " + e.getClass().getSimpleName();
        }
    }

    private static String quote(String value)
    {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    @FunctionalInterface
    private interface Detection
    {
        String run() throws Exception;
    }
}
