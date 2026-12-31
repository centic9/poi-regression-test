package org.dstadler.commoncrawl;

import org.apache.commons.lang3.JavaVersion;
import org.apache.commons.lang3.SystemUtils;
import org.apache.poi.stress.FileHandler;
import org.apache.poi.stress.OPCFileHandler;
import org.apache.poi.stress.XSLFFileHandler;
import org.apache.poi.stress.XSSFFileHandler;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FileHandlingRunnableTest {
    public static final File ROOT_DIR = new File("../download");

	@BeforeAll
	static void setUpClass() throws IOException {
		LoggingUtils.configureLog4j2();
	}

	@Test
    void testPrintInfo() {
        FileHandler handler = new OPCFileHandler();
        FileHandlingRunnable runnable = new FileHandlingRunnable(100, "testfile", handler, null, null);
        runnable.printInfo(1, ", some text");

        runnable = new FileHandlingRunnable(System.currentTimeMillis()- TimeUnit.MINUTES.toMillis(3),
                "testfile", handler, null, null);
        FileHandlingRunnable.count.set(283849392);
        FileHandlingRunnable.filesCount = 12382823L;
        FileHandlingRunnable.ignored.set(2234);
        FileHandlingRunnable.failed.set(8326);
        runnable.printInfo(2371623, ", some text");
    }

    @Test
    void testFile() {
        int failed = FileHandlingRunnable.failed.get();

        FileHandler handler = new XSSFFileHandler();
        FileHandlingRunnable runnable = new FileHandlingRunnable(0,
                "src/testpoi/resources/sample.xlsx",
                handler, new StringWriter(), null);
        runnable.run();

        assertEquals(failed, FileHandlingRunnable.failed.get(),
                "The file should not have failed, but count of failed files did increase");
    }

    @Test
    void testFailingFile() {
        int failed = FileHandlingRunnable.failed.get();

        FileHandler handler = new XSSFFileHandler();
        FileHandlingRunnable runnable = new FileHandlingRunnable(0,
                // simply run with any file so we check that no exception is
                // reported even if processing the file fails
                "src/test/resources/test.vm",
                handler, new StringWriter(), null);
        runnable.run();

        assertEquals(failed + 1, FileHandlingRunnable.failed.get(),
                "The file should have failed, but count of failed files did not match");
    }

    @Test
    void testCorpusFile() {
        assumeTrue(ROOT_DIR.exists(),
                "Need the corpus available at " + ROOT_DIR);
        assumeTrue(ROOT_DIR.isDirectory(),
                "Need a corpus-directory available at " + ROOT_DIR);

        FileHandler handler = new XSLFFileHandler();
        FileHandlingRunnable runnable = new FileHandlingRunnable(0,
                // simply run with any file so we check that no exception is
                // reported even if processing the file fails
                "../download/binaries.templates.cdn.office.net_support_templates_fr-fr_tf56227732_win32.potx",
                handler, new StringWriter(), null);
        runnable.run();
    }

    @Test
    void testStopThreadInterrupt() throws IOException, InterruptedException {
        AtomicInteger called = new AtomicInteger();
        CountDownLatch latch = new CountDownLatch(1);
        Thread t = new Thread(() -> {
            try {
                latch.countDown();

                Thread.sleep(30_000);
            } catch (InterruptedException e) {
                System.out.println("Expected interrupt, stopping: " + e);
            }
        });
        t.start();

        // wait for thread to start
        assertTrue(latch.await(5, TimeUnit.SECONDS));

        try (StringWriter writer = new StringWriter()) {
            FileHandlingRunnable.stopThread(writer, called::incrementAndGet, "somefile",
                    t, null);

            assertEquals(1, called.get());
            writer.flush();
            assertEquals("{\"fileName\":\"somefile\",\"timeout\":true,\"duration\":-1}\n", writer.toString());
        }

        assertFalse(t.isAlive());
    }

    @Test
    void testStopThreadStopped() throws IOException, InterruptedException {
        AtomicInteger called = new AtomicInteger();
        CountDownLatch latch = new CountDownLatch(1);
        Thread t = new Thread(() -> {
                latch.countDown();

                while (true) {
                    try {
                        Thread.sleep(30_000);
                    } catch (InterruptedException e) {
                        System.out.println("Expected interrupt, continuing: " + e);
                    }
                }
        });
        t.start();

        // wait for thread to start
        assertTrue(latch.await(5, TimeUnit.SECONDS));

        try (StringWriter writer = new StringWriter()) {
            try {
                FileHandlingRunnable.stopThread(writer, called::incrementAndGet, "somefile",
                        t, null);
            } catch (UnsupportedOperationException e) {
                Assumptions.assumeFalse(SystemUtils.isJavaVersionAtLeast(JavaVersion.JAVA_21),
                        "Thread.stop() throws in JDK 21 and newer: " + e);
            }

            assertEquals(1, called.get());
            writer.flush();
            assertEquals("{\"fileName\":\"somefile\",\"timeout\":true,\"duration\":-1}\n", writer.toString());
        }

        assertFalse(t.isAlive());
    }
}
