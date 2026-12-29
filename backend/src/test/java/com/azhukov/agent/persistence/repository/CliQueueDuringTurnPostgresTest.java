package com.azhukov.agent.persistence.repository;

import com.azhukov.agent.api.RuntimeSettingsController;
import com.azhukov.agent.api.dto.ChatRequest;
import com.azhukov.agent.api.dto.QueueRequest;
import com.azhukov.agent.core.agent.SessionTurnLockManager;
import com.azhukov.agent.persistence.PostgresTestContainer;
import com.azhukov.agent.persistence.entity.SessionEntity;
import com.azhukov.agent.service.CliTurnStateService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("slow")
class CliQueueDuringTurnPostgresTest extends PostgresTestContainer {
    @Autowired SessionRepository sessions;
    @Autowired RuntimeSettingsController runtimeSettingsController;
    @Autowired CliTurnStateService cliTurnStateService;
    @Autowired SessionTurnLockManager turnLocks;
    @Autowired TransactionTemplate transaction;

    @Test
    void queuePromptDuringActiveTurnIsStoredForTheNextTurn() throws Exception {
        UUID sessionId = transaction.execute(status -> {
            SessionEntity session = new SessionEntity();
            session.setUserId("queue-during-turn-owner");
            session.setModelProvider("noop");
            session.setModelName("noop");
            session.setCreatedAt(Instant.now());
            session.setUpdatedAt(Instant.now());
            session.setCliStateValue("queuedPrompt", "first queued prompt");
            return sessions.saveAndFlush(session).getId();
        });
        CountDownLatch turnPrepared = new CountDownLatch(1);
        CountDownLatch releaseTurn = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);

        try {
            var activeTurn = executor.submit(() -> turnLocks.withTurn(sessionId, () -> {
                String message = cliTurnStateService.apply(
                    ChatRequest.simple(sessionId, "active turn", null, null), sessionId
                ).message();
                turnPrepared.countDown();
                try {
                    assertThat(releaseTurn.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Active turn was interrupted", e);
                }
                return message;
            }));

            assertThat(turnPrepared.await(5, TimeUnit.SECONDS)).isTrue();
            executor.submit(() -> runtimeSettingsController.queuePrompt(
                new QueueRequest(sessionId.toString(), "next turn prompt")
            )).get(5, TimeUnit.SECONDS);
            assertThat(turnLocks.isBusy(sessionId)).isTrue();

            releaseTurn.countDown();
            assertThat(activeTurn.get(5, TimeUnit.SECONDS))
                .contains("first queued prompt")
                .doesNotContain("next turn prompt");

            String nextTurn = turnLocks.withTurn(sessionId, () -> cliTurnStateService.apply(
                ChatRequest.simple(sessionId, "next turn", null, null), sessionId
            ).message());
            assertThat(nextTurn).contains("next turn prompt");
            assertThat(sessions.findById(sessionId).orElseThrow().getCliStateValue("queuedPrompt")).isNull();
        } finally {
            releaseTurn.countDown();
            executor.shutdown();
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
            transaction.executeWithoutResult(status -> sessions.deleteById(sessionId));
        }
    }
}
