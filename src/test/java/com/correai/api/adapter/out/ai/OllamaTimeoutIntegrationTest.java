package com.correai.api.adapter.out.ai;

import com.correai.api.domain.model.coach.CoachUnavailableException;
import com.correai.api.domain.port.out.coach.CoachModelPort;
import com.correai.api.domain.port.out.coach.CoachToolbox;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** Ensures the global HTTP read timeout reaches the Ollama client, so a stuck model becomes a 503. */
@SpringBootTest
class OllamaTimeoutIntegrationTest {

    private static final HttpServer SLOW_OLLAMA = startSlowServer();

    @Autowired
    private CoachModelPort coachModel;

    @DynamicPropertySource
    static void ollamaProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.ollama.base-url",
                () -> "http://localhost:" + SLOW_OLLAMA.getAddress().getPort());
        registry.add("spring.http.clients.read-timeout", () -> "500ms");
        registry.add("spring.ai.retry.max-attempts", () -> "0");
    }

    @AfterAll
    static void stopServer() {
        SLOW_OLLAMA.stop(0);
    }

    @Test
    void chat_whenModelDoesNotAnswerInTime_shouldFailFastAsUnavailable() {
        long start = System.nanoTime();

        assertThatThrownBy(() -> coachModel.chat("regras", List.of(), "Oi", mock(CoachToolbox.class)))
                .isInstanceOf(CoachUnavailableException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
    }

    private static HttpServer startSlowServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                try {
                    Thread.sleep(5_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                exchange.close();
            });
            server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable, "slow-ollama");
                thread.setDaemon(true);
                return thread;
            }));
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
