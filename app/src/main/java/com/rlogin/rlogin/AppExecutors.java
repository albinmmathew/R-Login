package com.rlogin.rlogin;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared application-wide executor pools to prevent per-action thread leaks.
 */
public final class AppExecutors {

    private static final ExecutorService NETWORK_IO = Executors.newFixedThreadPool(4, new ThreadFactory() {
        private final AtomicInteger count = new AtomicInteger(1);

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "rlogin-net-" + count.getAndIncrement());
            t.setDaemon(true);
            return t;
        }
    });

    private AppExecutors() {}

    public static ExecutorService networkIO() {
        return NETWORK_IO;
    }
}
