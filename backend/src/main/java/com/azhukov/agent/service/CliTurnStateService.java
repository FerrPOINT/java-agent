package com.azhukov.agent.service;

import com.azhukov.agent.api.dto.ChatRequest;
import com.azhukov.agent.core.agent.CliStateApplier;
import com.azhukov.agent.persistence.entity.SessionEntity;
import com.azhukov.agent.persistence.repository.SessionRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/** Applies persisted CLI state and consumes one-shot queue state for a locked turn. */
@Service
@RequiredArgsConstructor
public class CliTurnStateService {

    private final SessionRepository sessionRepository;
    private final TransactionTemplate transactionTemplate;
    private final CliStateApplier cliStateApplier;

    public ChatRequest apply(ChatRequest request, UUID sessionId) {
        if (sessionId == null) {
            return cliStateApplier.apply(request, null).request();
        }

        return transactionTemplate.execute(status -> {
            SessionEntity session = sessionRepository.findByIdForUpdate(sessionId).orElse(null);
            if (session != null) {
                Hibernate.initialize(session.getCliState());
            }

            CliStateApplier.AppliedState applied = cliStateApplier.apply(request, session);
            if (session != null && applied.queuedPromptConsumed()) {
                session.removeCliStateValue("queuedPrompt");
            }
            return applied.request();
        });
    }
}
