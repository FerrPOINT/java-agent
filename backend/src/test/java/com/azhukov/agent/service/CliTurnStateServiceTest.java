package com.azhukov.agent.service;

import com.azhukov.agent.api.dto.ChatRequest;
import com.azhukov.agent.core.agent.CliStateApplier;
import com.azhukov.agent.core.agent.SessionTurnLockManager;
import com.azhukov.agent.persistence.entity.SessionEntity;
import com.azhukov.agent.persistence.repository.SessionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CliTurnStateServiceTest {

    private static final UUID SESSION_ID = UUID.fromString("5f6c26c4-8e63-4c12-8f25-269c22f0e150");

    private final SessionEntity session = new SessionEntity();
    private final SessionRepository sessionRepository = mock(SessionRepository.class);
    private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
    private final SessionTurnLockManager lockManager = new SessionTurnLockManager();
    private final CliTurnStateService service = new CliTurnStateService(
        sessionRepository, transactionTemplate, new CliStateApplier(null));
    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        session.setId(SESSION_ID);
        session.setUserId("default");
        when(sessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(null);
        });
        doAnswer(invocation -> {
            Consumer<?> callback = invocation.getArgument(0);
            callback.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        executor = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void shutDownExecutor() {
        executor.shutdownNow();
    }

    @Test
    void simultaneousReadersConsumeQueuedPromptOnlyOnce() throws Exception {
        session.setCliStateValue("queuedPrompt", "read once");
        CountDownLatch firstApplied = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondWaiting = new CountDownLatch(1);

        Future<String> first = executor.submit(() -> lockManager.withTurn(SESSION_ID, () -> {
            String message = service.apply(request("first"), SESSION_ID).message();
            firstApplied.countDown();
            await(releaseFirst);
            return message;
        }));
        assertThat(firstApplied.await(5, TimeUnit.SECONDS)).isTrue();

        Future<String> second = executor.submit(() -> {
            secondWaiting.countDown();
            return lockManager.withTurn(SESSION_ID,
                () -> service.apply(request("second"), SESSION_ID).message());
        });
        assertThat(secondWaiting.await(5, TimeUnit.SECONDS)).isTrue();
        releaseFirst.countDown();

        assertThat(first.get(5, TimeUnit.SECONDS)).contains("read once");
        assertThat(second.get(5, TimeUnit.SECONDS)).doesNotContain("[Queued context]").contains("second");
        assertThat(session.getCliStateValue("queuedPrompt")).isNull();
    }

    @Test
    void queueWrittenBetweenTurnsIsConsumedByTheNextTurn() {
        session.setCliStateValue("queuedPrompt", "first command");

        String first = lockManager.withTurn(SESSION_ID,
            () -> service.apply(request("first"), SESSION_ID).message());
        lockManager.withTurn(SESSION_ID, () -> {
            session.setCliStateValue("queuedPrompt", "new command");
            return null;
        });
        String second = lockManager.withTurn(SESSION_ID,
            () -> service.apply(request("second"), SESSION_ID).message());

        assertThat(first).contains("first command");
        assertThat(second).contains("new command").contains("second");
        assertThat(session.getCliStateValue("queuedPrompt")).isNull();
    }

    @Test
    void queueReadAndConsumptionShareOneDatabaseTransaction() {
        session.setCliStateValue("queuedPrompt", "consume atomically");

        ChatRequest applied = service.apply(request("next turn"), SESSION_ID);

        assertThat(applied.message()).contains("consume atomically");
        assertThat(session.getCliStateValue("queuedPrompt")).isNull();
        verify(transactionTemplate).execute(any());
        verify(transactionTemplate, never()).executeWithoutResult(any());
        verify(sessionRepository).findByIdForUpdate(SESSION_ID);
    }

    @Test
    void requestWithoutSessionDoesNotOpenDatabaseTransaction() {
        ChatRequest request = ChatRequest.simple(null, "first turn", null, null);

        assertThat(service.apply(request, null)).isSameAs(request);

        verify(transactionTemplate, never()).execute(any());
        verify(sessionRepository, never()).findByIdForUpdate(any());
    }

    private static ChatRequest request(String message) {
        return ChatRequest.simple(SESSION_ID, message, null, null);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting for turn release");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for turn release", exception);
        }
    }
}
