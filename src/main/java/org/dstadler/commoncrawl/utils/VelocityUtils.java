package org.dstadler.commoncrawl.utils;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;

import org.apache.velocity.Template;
import org.apache.velocity.VelocityContext;
import org.apache.velocity.app.VelocityEngine;
import org.apache.velocity.runtime.RuntimeConstants;
import org.apache.velocity.runtime.resource.loader.ClasspathResourceLoader;

/**
 * Helper methods for rendering the HTML reports from the data that
 * was read from the Derby database.
 */
public class VelocityUtils {
    private static final VelocityEngine VELOCITY_ENGINE = createVelocityEngine();

    private static VelocityEngine createVelocityEngine() {
        Properties p = new Properties();
        p.setProperty(RuntimeConstants.RESOURCE_LOADERS, "classpath");
        p.setProperty("resource.loader.classpath.class", ClasspathResourceLoader.class.getName());
        p.setProperty(RuntimeConstants.INPUT_ENCODING, StandardCharsets.UTF_8.name());

        VelocityEngine engine = new VelocityEngine(p);
        engine.init();
        return engine;
    }

    public static void render(Map<String,Object> objects, String templateName, File resultFile) throws IOException {
        VelocityContext context = new VelocityContext();

        for(Map.Entry<String,Object> item : objects.entrySet()) {
            context.put(item.getKey(), item.getValue());
        }

        Template template = VELOCITY_ENGINE.getTemplate(templateName, StandardCharsets.UTF_8.name());

        try (Writer writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(resultFile), StandardCharsets.UTF_8))) {
            template.merge(context, writer);
        }
    }
}
