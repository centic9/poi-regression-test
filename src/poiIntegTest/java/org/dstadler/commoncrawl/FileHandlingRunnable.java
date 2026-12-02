package org.dstadler.commoncrawl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.apache.commons.lang3.time.FastDateFormat;
import org.apache.commons.lang3.tuple.Pair;
import org.apache.poi.stress.BaseIntegrationTest;
import org.apache.poi.stress.FileHandler;
import org.apache.xmlbeans.impl.values.NamespaceContext;

import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.util.Date;
import java.util.Optional;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicInteger;

import static com.google.common.base.Preconditions.checkNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Runnable for testing one file.
 *
 * It also provides methods to forcefully kill a thread which is
 * not responding any more.
 *
 * When finished, it writes results to the output JSON file
 */
public final class FileHandlingRunnable implements Runnable {
    private final static Gson gson = new GsonBuilder().create();
    private final static FastDateFormat DATE_FORMAT = FastDateFormat.getInstance("MMM dd HH:mm:ss");

    // for stopping after a test takes too long
    protected static ConcurrentMap<String, Pair<Long,Thread>> startTimes = new ConcurrentSkipListMap<>();

    protected static long filesCount;
    protected static AtomicInteger
            count = new AtomicInteger(0),
            ignored = new AtomicInteger(0),
            failed = new AtomicInteger(0);

    private final long start;
    private final String file;
    private final FileHandler fileHandler;
    private final Writer resultWriter;
    private final File rootDir;

    public FileHandlingRunnable(long start, String file, FileHandler fileHandler, Writer resultWriter, File rootDir) {
        this.start = start;
        this.file = file;
        this.fileHandler = checkNotNull(fileHandler, "Did not get a handler for %s", file);
        this.resultWriter = resultWriter;
        this.rootDir = rootDir;
    }

    @Override
    public void run() {
        long fileStart = System.currentTimeMillis();

        Thread.currentThread().setName(file);

        // clear all thread locals to avoid memory leaks when threads are stopped forcefully
        // it seems sometimes memory is left over or reused in Java 17 when we call Thread.stop()
        org.apache.poi.util.ThreadLocalUtil.clearAllThreadLocals();
        org.apache.xmlbeans.ThreadLocalUtil.clearAllThreadLocals();

        System.out.println("Running file " + file + " using " + fileHandler.getClass().getSimpleName());

        BaseIntegrationTest main = new BaseIntegrationTest(rootDir, file, fileHandler);

        int localCount = count.incrementAndGet();
        try {
            startTimes.put(file, Pair.of(System.currentTimeMillis(), Thread.currentThread()));
            try {
                main.test();
            } finally {
                startTimes.remove(file);
            }

            writeResult(resultWriter, file, null, false, System.currentTimeMillis() - fileStart);

            printInfo(localCount, "");

            assertNull(NamespaceContext.getCurrent(),
                    "Expected all items on the stack to be consumed, but the namespace-stack still had items.");
        } catch (Throwable e) {
            failed.incrementAndGet();
            writeResult(resultWriter, file, e, false, -1);
            printInfo(localCount, ", failure: " + e);
        }
    }

    public void printInfo(int localCount, String info) {
        long diff = (System.currentTimeMillis() - start)/1000;
        long allCount = localCount+ignored.get();
        double countPerMinute = ((double)allCount)/diff*60;
        double remaining = filesCount-allCount;

        System.out.printf("%,d done, %,d ignored, thus %,d of %,d done, %,d failed, took %d seconds (%.2f minutes, " +
            "%.2f hours), %.2f per minute, %.2f%%, estimated remaining time: %.0f minutes, " +
            "estimated finish at: %s, %s using %s%s%n", localCount, ignored.get(), allCount, filesCount, failed.get(), diff,
            ((double)diff) / 60, ((double)diff) / 60 / 60, countPerMinute, ((double)allCount) / filesCount * 100,
            remaining / countPerMinute,
            DATE_FORMAT.format(DateUtils.addSeconds(new Date(), (int) (remaining*60/countPerMinute))), file,
            (fileHandler == null ? "<null>" : fileHandler.getClass().getSimpleName()), info);

        Optional<String> oldestFile = startTimes.keySet().stream().findFirst();
        long oldestStartTime = oldestFile.map(s -> {
            Pair<Long, Thread> value = startTimes.get(s);
            if (value == null) {
                return 0L;
            }
            return System.currentTimeMillis() - value.getLeft();
        }).orElse(0L);
        System.out.println("Oldest file still processing: (" + oldestStartTime + "ms): " + oldestFile.orElse("<none>"));

        /*for (Map.Entry<String, Pair<Long, Thread>> entry : startTimes.entrySet()) {
            long time = System.currentTimeMillis() - entry.getValue().getKey();
            System.out.println("Currently processing (" + time + "ms): " + entry.getKey());
        }*/
    }

    public static void writeResult(Writer resultWriter, String file, Throwable e, boolean timeout, long duration) {
        Result result = new Result(file, e, timeout, duration);

        // need to sync globally here to only ever write to the file from one thread
        //noinspection SynchronizationOnLocalVariableOrMethodParameter
        synchronized (resultWriter) {
            gson.toJson(result, resultWriter);
            try {
                resultWriter.append("\n");
            } catch (IOException e1) {
                throw new IllegalStateException(e1);
            }
        }
    }

    private static class Result {
        String fileName;
        String exceptionText;
        String exceptionStacktrace;
        boolean timeout;
        long duration;

        public Result(String fileName, Throwable exception, boolean timeout, long duration) {
            super();
            this.fileName = fileName;
            this.timeout = timeout;
            if(exception != null) {
                this.exceptionText = exception.toString();
                this.exceptionStacktrace = ExceptionUtils.getStackTrace(exception);
            }
            this.duration = duration;
        }
    }

    protected static void stopThread(Writer resultWriter, Runnable remove,
                                     String file, Thread thread, Throwable e) throws InterruptedException {
        thread.interrupt();

        // allow some time to stop
        for (int i = 0; i < 20; i++) {
            Thread.sleep(100);
            if (!thread.isAlive()) {
                break;
            }
        }

        // forcefully kill it
        //noinspection deprecation
        if (thread.isAlive()) {
            thread.stop();
        }

        // then remove it from the list
        remove.run();

        writeResult(resultWriter, file, e, true, -1);
    }
}
