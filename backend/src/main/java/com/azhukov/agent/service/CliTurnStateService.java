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
        SessionEntity session = sessionId == null ? null : transactionTemplate.execute(status -> {
            SessionEntity found = sessionRepository.findById(sessionId).orElse(null);
            if (found != null) {
                Hibernate.initialize(found.getCliState());
            }
            return found;
        });

        CliStateApplier.AppliedState applied = cliStateApplier.apply(request, session);
        if (session != null && applied.queuedPromptConsumed()) {
            transactionTemplate.executeWithoutResult(status ->
                sessionRepository.findById(sessionId)
                    .ifPresent(found -> found.removeCliStateValue("queuedPrompt")));
        }
        return applied.request();
    }
}
