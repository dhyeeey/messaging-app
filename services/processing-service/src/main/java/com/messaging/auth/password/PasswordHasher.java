package com.messaging.auth.password;

import com.messaging.auth.config.AuthProperties;
import com.messaging.common.web.error.ApiException;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Argon2id hashing on a small bounded pool of platform threads, so a burst of logins cannot occupy every
 * CPU and starve other requests (virtual threads would not limit this). A full queue answers 503.
 */
@Component
public class PasswordHasher implements DisposableBean {

    /** OWASP minimum for Argon2id: m = 19 MiB, t = 2, p = 1. */
    private static final PasswordEncoder ENCODER = new Argon2PasswordEncoder(16, 32, 1, 19 * 1024, 2);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final int QUEUE_CAPACITY = 256;

    private final ExecutorService executor;
    private volatile String dummyHash;

    public PasswordHasher(AuthProperties properties) {
        int threads = properties.passwordHashingThreads() > 0
                ? properties.passwordHashingThreads()
                : Math.max(2, Runtime.getRuntime().availableProcessors());
        this.executor = new ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                Thread.ofPlatform().name("argon2-", 0).daemon(true).factory(),
                new ThreadPoolExecutor.AbortPolicy());
    }

    public String hash(String rawPassword) {
        return run(() -> ENCODER.encode(rawPassword));
    }

    public boolean matches(String rawPassword, String hash) {
        return run(() -> ENCODER.matches(rawPassword, hash));
    }

    /** Spends the same time as a real check, so unknown accounts cannot be told apart by response time. */
    public void burn(String rawPassword) {
        String dummy = dummyHash;
        if (dummy == null) {
            dummy = hash("dummy-password-for-timing");
            dummyHash = dummy;
        }
        matches(rawPassword, dummy);
    }

    @Override
    public void destroy() {
        executor.shutdown();
    }

    private <T> T run(Callable<T> task) {
        try {
            return executor.submit(task).get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException | TimeoutException e) {
            throw busy();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw busy();
        } catch (ExecutionException e) {
            throw new IllegalStateException("Password hashing failed", e.getCause());
        }
    }

    private static ApiException busy() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BUSY", "Server is busy, please retry.");
    }
}
