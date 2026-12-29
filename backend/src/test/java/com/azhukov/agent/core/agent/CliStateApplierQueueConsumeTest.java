package com.azhukov.agent.core.agent;

import com.azhukov.agent.api.dto.ChatRequest;
import com.azhukov.agent.persistence.entity.SessionEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Hermes /queue parity: the queued prompt is merged into EXACTLY ONE next turn
 * (consume-once). Each apply reports its own consumption, and a second apply over the same
 * session must not re-merge the queued block.
 */
class CliStateApplierQueueConsumeTest {

    private ChatRequest full(String message, String queuedPrompt) {
        return new ChatRequest(null, message, null, null, null, null, null, null,
            null, null, null, null, null, null, queuedPrompt, null, null, null,
            null, null, null, null, null, null, null, null, null, null,
            null, null, null, null);
    }

    private ChatRequest minimalRequest(String message) {
        return full(message, null);
    }

    @Test
    void queuedPromptIsConsumedExactlyOnce() {
        CliStateApplier applier = new CliStateApplier(null);
        SessionEntity session = new SessionEntity();
        session.setUserId("u1");
        session.setCliStateValue("queuedPrompt", "remember this once");

        var first = applier.apply(minimalRequest("turn one"), session);
        assertThat(first.request().message()).contains("[Queued context]").contains("remember this once");
        assertThat(first.queuedPromptConsumed()).isTrue();

        // Simulate the caller's write-tx clear:
        session.removeCliStateValue("queuedPrompt");

        var second = applier.apply(minimalRequest("turn two"), session);
        assertThat(second.request().message()).doesNotContain("[Queued context]").contains("turn two");
        assertThat(second.queuedPromptConsumed()).isFalse();
    }

    @Test
    void requestCarriedQueuedPromptIsAlsoConsumed() {
        CliStateApplier applier = new CliStateApplier(null);
        SessionEntity session = new SessionEntity();
        session.setUserId("u1");

        ChatRequest withQueued = full("hello", "one-shot queue");
        var applied = applier.apply(withQueued, session);
        assertThat(applied.request().message()).contains("[Queued context]").contains("one-shot queue");
        assertThat(applied.queuedPromptConsumed()).isTrue();
    }
}
