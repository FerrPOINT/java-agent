package com.azhukov.agent.service;

import com.azhukov.agent.api.dto.ChatRequest;
import com.azhukov.agent.shared.dto.ChatResponseDto;
import com.azhukov.agent.api.dto.InsightsDto;
import com.azhukov.agent.api.dto.SessionSummaryDto;
import com.azhukov.agent.config.AgentProperties;
import com.azhukov.agent.core.agent.AgentRuntime;
import com.azhukov.agent.core.agent.CliStateApplier;
import com.azhukov.agent.core.agent.AgentSessionResolver;
import com.azhukov.agent.core.memory.MemoryProvider;
import com.azhukov.agent.core.memory.WriteApprovalGate;
import com.azhukov.agent.core.model.Message;
import com.azhukov.agent.core.model.Role;
import com.azhukov.agent.core.model.Session;
import com.azhukov.agent.core.model.ToolCall;
import com.azhukov.agent.core.model.TurnResult;
import com.azhukov.agent.core.skill.SkillBundleService;
import com.azhukov.agent.persistence.entity.MessageEntity;
import com.azhukov.agent.persistence.entity.SessionEntity;
import com.azhukov.agent.persistence.repository.MemoryRepository;
import com.azhukov.agent.persistence.repository.MessageRepository;
import com.azhukov.agent.persistence.repository.SessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.azhukov.agent.persistence.mapper.MessageMapper;
import com.azhukov.agent.persistence.mapper.SessionEntityMapper;
import org.mapstruct.factory.Mappers;
import com.azhukov.agent.api.mapper.DomainDtoMapper;
import com.azhukov.agent.api.mapper.OpenAiMapper;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.azhukov.agent.core.security.UserContext;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentRuntimeServiceTest {

    private static final UUID SESSION_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID EXISTING_SESSION_ID = UUID.fromString("22222222-3333-4444-5555-666666666666");
    private static final UUID UNKNOWN_SESSION_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final String USER_ID = "user-1";
    private static final String MODEL_PROVIDER = "openai-compatible";
    private static final String MODEL_NAME = "";
    private static final String USER_MESSAGE = "Hello, agent";
    private static final String ASSISTANT_REPLY = "Hi, how can I help?";
    private static final String TOOL_RESULT = "Paris";

    private AgentRuntime agentRuntime;
    private com.azhukov.agent.persistence.repository.BackgroundJobRepository backgroundJobs;
    private com.azhukov.agent.persistence.repository.SessionRepository sessionRepository;
    private com.azhukov.agent.persistence.repository.MessageRepository messageRepository;
    private SessionTitleService sessionTitleService;
    private MemoryProvider memoryProvider;
    private MemoryRepository memoryRepository;
    private WriteApprovalGate writeApprovalGate;
    private ConversationCompressor conversationCompressor;
    private UsageTracker usageTracker;
    private TurnUsageCollector turnUsageCollector;
    private AgentRuntimeService agentRuntimeService;
    private AgentProperties properties;
    private SkillBundleService skillBundleService;
    private com.azhukov.agent.core.skill.SkillManager skillManager;
    private com.azhukov.agent.client.mcp.McpLifecycleManager mcpLifecycleManager;
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        agentRuntime = mock(AgentRuntime.class);
        sessionRepository = mock(com.azhukov.agent.persistence.repository.SessionRepository.class);
        when(sessionRepository.findMessageParentId(SESSION_ID)).thenReturn(Optional.of(SESSION_ID));
        when(sessionRepository.findMessageParentId(EXISTING_SESSION_ID)).thenReturn(Optional.of(EXISTING_SESSION_ID));
        messageRepository = mock(com.azhukov.agent.persistence.repository.MessageRepository.class);
        sessionTitleService = mock(SessionTitleService.class);
        memoryProvider = mock(MemoryProvider.class);
        memoryRepository = mock(com.azhukov.agent.persistence.repository.MemoryRepository.class);
        writeApprovalGate = mock(WriteApprovalGate.class);
        conversationCompressor = mock(ConversationCompressor.class);
        usageTracker = mock(UsageTracker.class);
        turnUsageCollector = mock(TurnUsageCollector.class);
        properties = mock(AgentProperties.class);
        AgentProperties.ModelProperties modelProps = mock(AgentProperties.ModelProperties.class);
        when(modelProps.getModelName()).thenReturn(MODEL_NAME);
        when(properties.getModel()).thenReturn(modelProps);
        skillBundleService = mock(SkillBundleService.class);
        skillManager = mock(com.azhukov.agent.core.skill.SkillManager.class);
        mcpLifecycleManager = mock(com.azhukov.agent.client.mcp.McpLifecycleManager.class);
        transactionTemplate = mock(TransactionTemplate.class);
        // TransactionTemplate executes the callback immediately
        when(transactionTemplate.execute(any())).thenAnswer(inv -> {
            org.springframework.transaction.support.TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(null);
        });

        backgroundJobs = mock(com.azhukov.agent.persistence.repository.BackgroundJobRepository.class);
        agentRuntimeService = new AgentRuntimeService(
            agentRuntime,
            backgroundJobs,
            sessionRepository,
            messageRepository,
            sessionTitleService,
            memoryProvider,
            memoryRepository,
            writeApprovalGate,
            conversationCompressor,
            usageTracker,
            turnUsageCollector,
            properties,
            Mappers.getMapper(SessionEntityMapper.class),
            Mappers.getMapper(MessageMapper.class),
            Mappers.getMapper(DomainDtoMapper.class),
            skillBundleService,
            skillManager,
            mcpLifecycleManager,
            new com.fasterxml.jackson.databind.ObjectMapper(),
            new RuntimeConfigService(),
            transactionTemplate,
            new AgentSessionResolver(sessionStorePort(), Mappers.getMapper(SessionEntityMapper.class), transactionTemplate, mock(com.azhukov.agent.core.ports.MessageStorePort.class), mock(com.azhukov.agent.core.agent.SessionLineageService.class), mock(com.azhukov.agent.core.agent.ProjectContextDetector.class)),
            new CliTurnStateService(sessionRepository, transactionTemplate, new CliStateApplier(null)),
            new SessionCompressionHelper(messageRepository, Mappers.getMapper(MessageMapper.class), conversationCompressor, org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class, org.mockito.Mockito.RETURNS_SELF), org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class)),
            mock(com.azhukov.agent.core.context.ContextCompressor.class),
            mock(com.azhukov.agent.core.metadata.ModelMetadataService.class), null,
            null, null, new com.azhukov.agent.core.agent.SessionTurnLockManager()
        );
    }

    @org.junit.jupiter.api.AfterEach
    void closeBackgroundFixture() {
        UserContext.clear();
        com.azhukov.agent.core.security.NativeIdentityOrigin.clear();
        ((java.util.concurrent.ExecutorService) org.springframework.test.util.ReflectionTestUtils
            .getField(agentRuntimeService, "backgroundExecutor")).shutdownNow();
    }

    @Test
    void failedApprovalReturnsFalseThroughBothTransactionProxies() {
        var repository = mock(com.azhukov.agent.core.ports.PendingMemoryStorePort.class);
        var provider = mock(MemoryProvider.class);
        var row = new com.azhukov.agent.persistence.entity.PendingMemoryEntity();
        UUID id = UUID.randomUUID();
        row.setId(id);
        row.setUserId("owner");
        row.setStatus("pending");
        row.setAction("batch");
        row.setTarget("memory");
        row.setContent("[{\"action\":\"add\",\"content\":\"fact\"}]");
        when(repository.findByIdAndUserId(id, "owner")).thenReturn(Optional.of(row));
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(
            "jdbc:h2:mem:service-" + id + ";DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(source);
        jdbc.execute("CREATE TABLE marker (id INTEGER)");
        when(provider.applyBatch(eq("owner"), eq("memory"), org.mockito.ArgumentMatchers.anyList(),
            org.mockito.ArgumentMatchers.anyMap())).thenAnswer(invocation -> {
                jdbc.update("INSERT INTO marker VALUES (1)");
                throw new IllegalStateException("rejected");
            });
        var manager = new org.springframework.jdbc.datasource.DataSourceTransactionManager(source);
        var attributes = new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource();
        var providerProxy = new org.springframework.aop.framework.ProxyFactory(provider);
        var required = new org.springframework.transaction.interceptor.MatchAlwaysTransactionAttributeSource();
        required.setTransactionAttribute(new org.springframework.transaction.interceptor.DefaultTransactionAttribute());
        providerProxy.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(manager, required));
        var gate = new WriteApprovalGate(repository, (MemoryProvider) providerProxy.getProxy(), new AgentProperties());
        var gateProxy = new org.springframework.aop.framework.ProxyFactory(gate);
        gateProxy.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(manager, attributes));
        org.springframework.test.util.ReflectionTestUtils.setField(agentRuntimeService, "writeApprovalGate", gateProxy.getProxy());
        var serviceProxy = new org.springframework.aop.framework.ProxyFactory(agentRuntimeService);
        serviceProxy.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(manager, attributes));
        var proxied = (AgentRuntimeService) serviceProxy.getProxy();
        assertThat(proxied.approvePendingMemory(new com.azhukov.agent.api.dto.ApproveMemoryRequest("owner", id))).isFalse();
        assertThat(row.getStatus()).isEqualTo("pending");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM marker", Integer.class)).isZero();
        verify(repository, never()).save(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"personal", "gateway", "central"})
    void backgroundSubmissionPersistsOwnerAndCarriesOriginalAuthority(String mode) throws Exception {
        String owner = "gateway".equals(mode) ? "456" : "personal".equals(mode) ? "personal-caller" : "central-human";
        String principal = "gateway".equals(mode) ? "technical-gateway" : owner;
        var origin = "central".equals(mode) ? null :
            new com.azhukov.agent.core.security.NativeIdentityOrigin.Origin(
                "gateway".equals(mode) ? com.azhukov.agent.core.security.NativeIdentityOrigin.Kind.GATEWAY_KEY
                    : com.azhukov.agent.core.security.NativeIdentityOrigin.Kind.USER_API_KEY,
                principal, "gateway".equals(mode));
        var proof = "central".equals(mode) ? new com.pdlc.auth.HumanApplicationAccess(owner, "user",
            java.util.Set.of("java-agent"), 7, true, Instant.now().plusSeconds(60),
            System.nanoTime() + TimeUnit.SECONDS.toNanos(60)) : null;
        if (proof != null) UserContext.setCentral(proof);
        else UserContext.set(principal, "gateway".equals(mode) ? UserContext.ROLE_ADMIN : UserContext.ROLE_USER);
        com.azhukov.agent.core.security.NativeIdentityOrigin.bind(origin);

        UUID jobId = UUID.randomUUID();
        var savedJob = new java.util.concurrent.atomic.AtomicReference<com.azhukov.agent.persistence.entity.BackgroundJobEntity>();
        var observedSessionOwner = new java.util.concurrent.atomic.AtomicReference<String>();
        var observedPrincipal = new java.util.concurrent.atomic.AtomicReference<String>();
        var observedProof = new java.util.concurrent.atomic.AtomicReference<com.pdlc.auth.HumanApplicationAccess>();
        var observedOrigin = new java.util.concurrent.atomic.AtomicReference<com.azhukov.agent.core.security.NativeIdentityOrigin.Origin>();
        var status = new java.util.concurrent.atomic.AtomicReference<String>();
        var finished = new CountDownLatch(1);
        when(backgroundJobs.save(any())).thenAnswer(call -> {
            com.azhukov.agent.persistence.entity.BackgroundJobEntity job = call.getArgument(0);
            job.setId(jobId);
            savedJob.set(job);
            return job;
        });
        when(sessionRepository.save(any(SessionEntity.class))).thenAnswer(call -> {
            SessionEntity session = call.getArgument(0);
            session.setId(SESSION_ID);
            return session;
        });
        when(agentRuntime.runTurn(any(Session.class), eq("background work"))).thenAnswer(call -> {
            observedSessionOwner.set(call.<Session>getArgument(0).userId());
            observedPrincipal.set(UserContext.getUserId());
            observedProof.set(UserContext.centralAccess());
            observedOrigin.set(com.azhukov.agent.core.security.NativeIdentityOrigin.current());
            return new TurnResult(List.of(Message.assistant("done", 1)), true, null);
        });
        org.mockito.Mockito.doAnswer(call -> {
            status.set(call.getArgument(1));
            finished.countDown();
            return null;
        }).when(backgroundJobs).finish(eq(jobId), anyString(), anyString(), any(Instant.class));

        UUID submitted = agentRuntimeService.submitBackgroundJob(
            "background work", null, false, "gateway".equals(mode) ? owner : null);
        assertThat(submitted).isEqualTo(jobId);
        assertThat(finished.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(status.get()).isEqualTo("DONE");
        assertThat(savedJob.get().getUserId()).isEqualTo(owner);
        assertThat(observedSessionOwner.get()).isEqualTo(owner);
        assertThat(observedPrincipal.get()).isEqualTo(principal);
        if (proof != null) assertThat(observedProof.get()).isSameAs(proof);
        else assertThat(observedProof.get()).isNull();
        if (origin != null) assertThat(observedOrigin.get()).isSameAs(origin);
        else assertThat(observedOrigin.get()).isNull();
        assertThat(UserContext.getUserId()).isEqualTo(principal);
    }

    @Test
    void backgroundSubmissionRejectsForeignOwnerAndParentBeforeSaving() {
        UserContext.set("caller-a", UserContext.ROLE_USER);
        assertThatThrownBy(() -> agentRuntimeService.submitBackgroundJob("work", null, false, "caller-b"))
            .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(newSessionEntity(SESSION_ID, "caller-b", "foreign")));
        assertThatThrownBy(() -> agentRuntimeService.submitBackgroundJob("work", SESSION_ID.toString(), false, null))
            .isInstanceOf(SecurityException.class);
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> agentRuntimeService.submitBackgroundJob("work", SESSION_ID.toString(), false, null))
            .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        org.mockito.Mockito.verifyNoInteractions(backgroundJobs);
        org.mockito.Mockito.verifyNoInteractions(agentRuntime);
    }

    @Test
    void runTurnCreatesNewSessionWhenSessionIdIsNull() {
        ChatRequest request = ChatRequest.simple(null, USER_MESSAGE, null, null);
        UserContext.set("scoped-user", UserContext.ROLE_USER);
        try {
            SessionEntity savedEntity = newSessionEntity(SESSION_ID, USER_ID, "New chat");
            when(sessionRepository.save(any(SessionEntity.class))).thenReturn(savedEntity);

            TurnResult result = new TurnResult(
                List.of(Message.user(USER_MESSAGE), Message.assistant(ASSISTANT_REPLY, 1)),
                true,
                null
            );
            when(agentRuntime.runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any())).thenReturn(result);

            ChatResponseDto response = agentRuntimeService.runTurn(request);

            assertThat(response.sessionId()).isEqualTo(SESSION_ID);
            assertThat(response.content()).isEqualTo(ASSISTANT_REPLY);
            assertThat(response.completed()).isTrue();

            ArgumentCaptor<SessionEntity> sessionCaptor = ArgumentCaptor.forClass(SessionEntity.class);
            verify(sessionRepository).save(sessionCaptor.capture());
            SessionEntity created = sessionCaptor.getValue();
            assertThat(created.getUserId()).isEqualTo("scoped-user");
            assertThat(created.getModelProvider()).isEqualTo(MODEL_PROVIDER);
            assertThat(created.getModelName()).isEqualTo(MODEL_NAME);
            assertThat(created.getTitle()).isEqualTo("New chat");

            verify(agentRuntime).runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any());
            verify(sessionTitleService).maybeUpdateTitle(SESSION_ID, result.messages(), true);
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void syncSessionCreationRespectsAuthenticatedIdentityAndGatewayAuthor() {
        var turn = new TurnResult(List.of(Message.user(USER_MESSAGE), Message.assistant(ASSISTANT_REPLY, 1)), true, null);
        when(agentRuntime.runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any())).thenReturn(turn);
        when(sessionRepository.save(any(SessionEntity.class))).thenAnswer(invocation -> {
            SessionEntity entity = invocation.getArgument(0);
            entity.setId(UUID.randomUUID());
            return entity;
        });
        try {
            var request = ChatRequest.simple(null, USER_MESSAGE, null, null).withUserId("telegram-author");
            UserContext.set("ordinary-user", UserContext.ROLE_USER);
            agentRuntimeService.runTurn(request);
            UserContext.setCentral(new com.pdlc.auth.HumanApplicationAccess("central-human", "admin",
                java.util.Set.of("java-agent"), 1, true, Instant.now().plusSeconds(60), System.nanoTime() + 60_000_000_000L));
            agentRuntimeService.runTurn(request);
            UserContext.set("gateway", UserContext.ROLE_ADMIN);
            agentRuntimeService.runTurn(request);
            ArgumentCaptor<SessionEntity> captured = ArgumentCaptor.forClass(SessionEntity.class);
            verify(sessionRepository, times(3)).save(captured.capture());
            assertThat(captured.getAllValues()).extracting(SessionEntity::getUserId)
                .containsExactly("ordinary-user", "central-human", "telegram-author");
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void runTurnLoadsExistingSessionByUuid() {
        ChatRequest request = ChatRequest.simple(EXISTING_SESSION_ID, USER_MESSAGE, null, null);

        SessionEntity existing = newSessionEntity(EXISTING_SESSION_ID, USER_ID, "Existing chat");
        existing.setModelProvider(MODEL_PROVIDER);
        existing.setModelName("gpt-4");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(existing));

        TurnResult result = new TurnResult(
            List.of(Message.user(USER_MESSAGE), Message.assistant(ASSISTANT_REPLY, 2)),
            true,
            null
        );
        when(agentRuntime.runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any())).thenReturn(result);

        ChatResponseDto response = agentRuntimeService.runTurn(request);

        assertThat(response.sessionId()).isEqualTo(EXISTING_SESSION_ID);
        assertThat(response.content()).isEqualTo(ASSISTANT_REPLY);

        verify(sessionRepository, never()).save(any(SessionEntity.class));
        verify(agentRuntime).runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any());
        verify(sessionTitleService).maybeUpdateTitle(EXISTING_SESSION_ID, result.messages(), false);
    }

    @Test
    void runTurnRejectsAnotherUsersExistingSessionBeforeResolvingIt() {
        SessionEntity foreign = newSessionEntity(EXISTING_SESSION_ID, "other-user", "Foreign");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(foreign));
        UserContext.set(USER_ID, UserContext.ROLE_USER);
        try {
            assertThatThrownBy(() -> agentRuntimeService.runTurn(
                ChatRequest.simple(EXISTING_SESSION_ID, USER_MESSAGE, null, null)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("does not belong");
            verify(agentRuntime, never()).runTurn(any(Session.class), anyString(), any(), any());
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void runDelegateCreatesSessionForAuthenticatedUser() {
        ChatRequest request = ChatRequest.simple(null, USER_MESSAGE, 3, null);
        UserContext.set("scoped-user", UserContext.ROLE_USER);
        try {
            SessionEntity savedEntity = newSessionEntity(SESSION_ID, USER_ID, "New chat");
            when(sessionRepository.save(any(SessionEntity.class))).thenReturn(savedEntity);
            TurnResult result = new TurnResult(
                List.of(Message.user(USER_MESSAGE), Message.assistant(ASSISTANT_REPLY, 1)),
                true,
                null);
            when(agentRuntime.runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any())).thenReturn(result);

            agentRuntimeService.runDelegate(request);

            ArgumentCaptor<SessionEntity> sessionCaptor = ArgumentCaptor.forClass(SessionEntity.class);
            verify(sessionRepository).save(sessionCaptor.capture());
            assertThat(sessionCaptor.getValue().getUserId()).isEqualTo("scoped-user");
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void runDelegateCreatesSessionWithDelegationDepthMetadata() {
        ChatRequest request = ChatRequest.simple(null, USER_MESSAGE, 3, null);

        SessionEntity savedEntity = newSessionEntity(SESSION_ID, USER_ID, "New chat");
        when(sessionRepository.save(any(SessionEntity.class))).thenReturn(savedEntity);

        TurnResult result = new TurnResult(
            List.of(Message.user(USER_MESSAGE), Message.assistant(ASSISTANT_REPLY, 1)),
            true,
            null
        );
        when(agentRuntime.runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any())).thenReturn(result);

        ChatResponseDto response = agentRuntimeService.runDelegate(request);

        assertThat(response.sessionId()).isEqualTo(SESSION_ID);
        assertThat(response.content()).isEqualTo(ASSISTANT_REPLY);

        ArgumentCaptor<Session> sessionCaptor = ArgumentCaptor.forClass(Session.class);
        verify(agentRuntime).runTurn(sessionCaptor.capture(), eq(USER_MESSAGE), eq(List.of()), any());
        assertThat(sessionCaptor.getValue().metadata()).containsEntry("delegation_depth", "3");

        verify(sessionRepository).save(any(SessionEntity.class));
        verify(sessionTitleService, never()).maybeUpdateTitle(any(UUID.class), any(List.class), eq(true));
    }

    @Test
    void persistsUserAssistantAndToolMessages() {
        ChatRequest request = ChatRequest.simple(EXISTING_SESSION_ID, USER_MESSAGE, null, null);

        SessionEntity existing = newSessionEntity(EXISTING_SESSION_ID, USER_ID, "Tool chat");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(existing));

        ToolCall toolCall = new ToolCall("call-1", "weather", "{\"city\":\"Paris\"}");
        Message assistantWithTool = Message.assistantWithToolCalls(
            "Let me check the weather.",
            List.of(toolCall),
            1
        );
        Message toolResponse = Message.toolResult("call-1", TOOL_RESULT, 1);
        Message finalAssistant = Message.assistant("The weather in Paris is sunny.", 1);

        TurnResult result = new TurnResult(
            List.of(Message.user(USER_MESSAGE), assistantWithTool, toolResponse, finalAssistant),
            true,
            null
        );
        when(agentRuntime.runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any())).thenReturn(result);

        agentRuntimeService.runTurn(request);

        ArgumentCaptor<java.util.List<MessageEntity>> messageCaptor = ArgumentCaptor.forClass(java.util.List.class);
        verify(messageRepository).saveAll(messageCaptor.capture());

        List<MessageEntity> saved = messageCaptor.getValue();
        assertThat(saved).hasSize(4);

        assertThat(saved.get(0).getSessionId()).isEqualTo(EXISTING_SESSION_ID);
        assertThat(saved.get(0).getRole()).isEqualTo("user");
        assertThat(saved.get(0).getContent()).isEqualTo(USER_MESSAGE);

        assertThat(saved.get(1).getRole()).isEqualTo("assistant");
        assertThat(saved.get(1).getContent()).isEqualTo("Let me check the weather.");
        assertThat(saved.get(1).getToolCallName()).isEqualTo("weather");
        assertThat(saved.get(1).getToolCallArguments()).isEqualTo("{\"city\":\"Paris\"}");

        assertThat(saved.get(2).getRole()).isEqualTo("tool");
        assertThat(saved.get(2).getContent()).isEqualTo(TOOL_RESULT);
        assertThat(saved.get(2).getToolCallId()).isEqualTo("call-1");

        assertThat(saved.get(3).getRole()).isEqualTo("assistant");
        assertThat(saved.get(3).getContent()).isEqualTo("The weather in Paris is sunny.");
    }

    @Test
    void createsNewSessionWhenSessionIdNotFoundInBackend() {
        ChatRequest request = ChatRequest.simple(UNKNOWN_SESSION_ID, USER_MESSAGE, null, null);
        when(sessionRepository.findById(UNKNOWN_SESSION_ID)).thenReturn(Optional.empty());
        SessionEntity savedEntity = newSessionEntity(SESSION_ID, USER_ID, "New chat");
        when(sessionRepository.save(any(SessionEntity.class))).thenReturn(savedEntity);

        TurnResult result = new TurnResult(
            List.of(Message.user(USER_MESSAGE), Message.assistant(ASSISTANT_REPLY, 1)),
            true,
            null
        );
        when(agentRuntime.runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any())).thenReturn(result);

        ChatResponseDto response = agentRuntimeService.runTurn(request);

        assertThat(response.sessionId()).isEqualTo(SESSION_ID);
        assertThat(response.content()).isEqualTo(ASSISTANT_REPLY);
        verify(sessionRepository).save(any(SessionEntity.class));
        verify(agentRuntime).runTurn(any(Session.class), eq(USER_MESSAGE), eq(List.of()), any());
    }

    @Test
    void installBundleDelegatesToSkillBundleService() {
        agentRuntimeService.installBundle("my-bundle");
        verify(skillBundleService).install("my-bundle");
    }

    @Test
    void uninstallBundleDelegatesToSkillBundleService() {
        agentRuntimeService.uninstallBundle("my-bundle");
        verify(skillBundleService).uninstall("my-bundle");
    }

    // ── BUG 1: getContext() must populate goal / goalPaused / subgoals ──

    @Test
    void getContextReturnsGoalFieldsFromSessionCliState() {
        SessionEntity entity = newSessionEntity(SESSION_ID, USER_ID, "goal session");
        entity.setCliStateValue("goal", "fix all bugs");
        entity.setCliStateValue("goalPaused", "false");
        entity.setCliStateValue("subgoals", "bug1\nbug2\nbug3");
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(entity));
        when(messageRepository.findBySessionIdOrderByCreatedAtAsc(SESSION_ID))
            .thenReturn(List.of());

        com.azhukov.agent.api.dto.ContextInfoDto ctx = agentRuntimeService.getContext(SESSION_ID);

        assertThat(ctx.goal()).isEqualTo("fix all bugs");
        assertThat(ctx.goalPaused()).isFalse();
        assertThat(ctx.subgoals()).isEqualTo("bug1\nbug2\nbug3");
    }

    @Test
    void getContextReturnsNullGoalFieldsWhenNotSet() {
        SessionEntity entity = newSessionEntity(SESSION_ID, USER_ID, "no-goal session");
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(entity));
        when(messageRepository.findBySessionIdOrderByCreatedAtAsc(SESSION_ID))
            .thenReturn(List.of());

        com.azhukov.agent.api.dto.ContextInfoDto ctx = agentRuntimeService.getContext(SESSION_ID);

        assertThat(ctx.goal()).isNull();
        assertThat(ctx.goalPaused()).isNull();
        assertThat(ctx.subgoals()).isNull();
    }

    @Test
    void getContextReturnsNullGoalFieldsWhenSessionNotFound() {
        when(sessionRepository.findById(UNKNOWN_SESSION_ID)).thenReturn(Optional.empty());
        when(messageRepository.findBySessionIdOrderByCreatedAtAsc(UNKNOWN_SESSION_ID))
            .thenReturn(List.of());

        com.azhukov.agent.api.dto.ContextInfoDto ctx = agentRuntimeService.getContext(UNKNOWN_SESSION_ID);

        assertThat(ctx.goal()).isNull();
        assertThat(ctx.goalPaused()).isNull();
        assertThat(ctx.subgoals()).isNull();
    }

    @Test
    void getContextGoalPausedTrueWhenCliStateSaysTrue() {
        SessionEntity entity = newSessionEntity(SESSION_ID, USER_ID, "paused goal");
        entity.setCliStateValue("goal", "fix all bugs");
        entity.setCliStateValue("goalPaused", "true");
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(entity));
        when(messageRepository.findBySessionIdOrderByCreatedAtAsc(SESSION_ID))
            .thenReturn(List.of());

        com.azhukov.agent.api.dto.ContextInfoDto ctx = agentRuntimeService.getContext(SESSION_ID);

        assertThat(ctx.goal()).isEqualTo("fix all bugs");
        assertThat(ctx.goalPaused()).isTrue();
    }

    @Test
    void concurrentSameSessionRequestsSerializePersistenceAndRuntime() throws Exception {
        SessionEntity existing = newSessionEntity(EXISTING_SESSION_ID, USER_ID, "concurrent chat");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(existing));
        TurnResult first = new TurnResult(List.of(
            Message.user("first"), Message.assistant("FIRST", 1)), true, null);
        TurnResult second = new TurnResult(List.of(
            Message.user("second"), Message.assistant("SECOND", 2)), true, null);
        CountDownLatch firstRuntimeEntered = new CountDownLatch(1);
        CountDownLatch releaseFirstRuntime = new CountDownLatch(1);
        AtomicInteger concurrentRuntimeCalls = new AtomicInteger();
        AtomicInteger maxConcurrentRuntimeCalls = new AtomicInteger();
        when(agentRuntime.runTurn(any(Session.class), anyString(), eq(List.of()), any()))
            .thenAnswer(invocation -> {
                int active = concurrentRuntimeCalls.incrementAndGet();
                maxConcurrentRuntimeCalls.accumulateAndGet(active, Math::max);
                try {
                    if ("first".equals(invocation.getArgument(1))) {
                        firstRuntimeEntered.countDown();
                        releaseFirstRuntime.await(5, TimeUnit.SECONDS);
                        return first;
                    }
                    return second;
                } finally {
                    concurrentRuntimeCalls.decrementAndGet();
                }
            });

        ChatResponseDto[] responses = new ChatResponseDto[2];
        Thread firstThread = new Thread(() -> responses[0] = agentRuntimeService.runTurn(
            ChatRequest.simple(EXISTING_SESSION_ID, "first", null, null)));
        Thread secondThread = new Thread(() -> responses[1] = agentRuntimeService.runTurn(
            ChatRequest.simple(EXISTING_SESSION_ID, "second", null, null)));

        firstThread.start();
        assertThat(firstRuntimeEntered.await(5, TimeUnit.SECONDS)).isTrue();
        secondThread.start();
        Thread.sleep(100);
        assertThat(maxConcurrentRuntimeCalls.get()).isEqualTo(1);
        releaseFirstRuntime.countDown();
        firstThread.join(5_000);
        secondThread.join(5_000);

        assertThat(responses[0].content()).isEqualTo("FIRST");
        assertThat(responses[1].content()).isEqualTo("SECOND");
        assertThat(maxConcurrentRuntimeCalls.get()).isEqualTo(1);
    }

    private SessionEntity newSessionEntity(UUID id, String userId, String title) {
        SessionEntity entity = new SessionEntity();
        entity.setId(id);
        entity.setUserId(userId);
        entity.setTitle(title);
        entity.setModelProvider(MODEL_PROVIDER);
        entity.setModelName(MODEL_NAME);
        entity.setCreatedAt(Instant.EPOCH);
        entity.setUpdatedAt(Instant.EPOCH);
        return entity;
    }

    // ── Ownership guard regression tests ──────────────────────────

    @Test
    void getContextThrowsForOtherUserSession() {
        SessionEntity otherUserSession = newSessionEntity(EXISTING_SESSION_ID, "other-user", "Other");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(otherUserSession));
        UserContext.set("user-1", UserContext.ROLE_USER);
        try {
            assertThatThrownBy(() -> agentRuntimeService.getContext(EXISTING_SESSION_ID))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("does not belong");
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void getContextAllowsForOwnSession() {
        SessionEntity ownSession = newSessionEntity(EXISTING_SESSION_ID, USER_ID, "Mine");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(ownSession));
        when(messageRepository.findBySessionIdOrderByCreatedAtAsc(EXISTING_SESSION_ID))
            .thenReturn(List.of());
        UserContext.set(USER_ID, UserContext.ROLE_USER);
        try {
            var ctx = agentRuntimeService.getContext(EXISTING_SESSION_ID);
            assertThat(ctx).isNotNull();
            assertThat(ctx.messageCount()).isEqualTo(0);
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void getContextAllowsAdminAccessToAnySession() {
        SessionEntity otherUserSession = newSessionEntity(EXISTING_SESSION_ID, "other-user", "Other");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(otherUserSession));
        when(messageRepository.findBySessionIdOrderByCreatedAtAsc(EXISTING_SESSION_ID))
            .thenReturn(List.of());
        UserContext.set("admin-id", UserContext.ROLE_ADMIN);
        try {
            var ctx = agentRuntimeService.getContext(EXISTING_SESSION_ID);
            assertThat(ctx).isNotNull();
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void resetSessionThrowsForOtherUserSession() {
        SessionEntity otherUserSession = newSessionEntity(EXISTING_SESSION_ID, "other-user", "Other");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(otherUserSession));
        UserContext.set("user-1", UserContext.ROLE_USER);
        try {
            assertThatThrownBy(() -> agentRuntimeService.resetSession(EXISTING_SESSION_ID))
                .isInstanceOf(SecurityException.class);
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void getUsageThrowsForOtherUserSession() {
        SessionEntity otherUserSession = newSessionEntity(EXISTING_SESSION_ID, "other-user", "Other");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(otherUserSession));
        UserContext.set("user-1", UserContext.ROLE_USER);
        try {
            assertThatThrownBy(() -> agentRuntimeService.getUsage(EXISTING_SESSION_ID))
                .isInstanceOf(SecurityException.class);
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void listSessionsReturnsCurrentUserSessionsOnly() {
        SessionEntity ownSession = newSessionEntity(EXISTING_SESSION_ID, "user-1", "Mine");
        org.springframework.data.domain.Page<SessionEntity> page =
            new org.springframework.data.domain.PageImpl<>(List.of(ownSession));
        when(sessionRepository.findAllByUserIdAndProfile(eq("user-1"), eq("default"), any()))
            .thenReturn(page);
        UserContext.set("user-1", UserContext.ROLE_USER);
        try {
            var sessions = agentRuntimeService.listSessions();
            assertThat(sessions).hasSize(1);
            assertThat(sessions.get(0).userId()).isEqualTo("user-1");
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void heartbeatTurnRejectsForeignSessionBeforeRuntimeTurn() {
        SessionEntity otherUserSession = newSessionEntity(EXISTING_SESSION_ID, "other-user", "Other");
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(otherUserSession));
        UserContext.set(USER_ID, UserContext.ROLE_USER);
        try {
            assertThatThrownBy(() -> agentRuntimeService.runHeartbeatTurn(EXISTING_SESSION_ID, "heartbeat", "default"))
                .isInstanceOf(SecurityException.class);
            verify(agentRuntime, never()).runTurn(any(Session.class), eq("heartbeat"));
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void listActiveAgentsReturnsOnlyCurrentUsersSessions() {
        SessionEntity ownSession = newSessionEntity(EXISTING_SESSION_ID, USER_ID, "Mine");
        org.springframework.data.domain.Page<SessionEntity> page =
            new org.springframework.data.domain.PageImpl<>(List.of(ownSession));
        when(sessionRepository.findAllByUserIdAndProfile(eq(USER_ID), eq("default"), any())).thenReturn(page);
        UserContext.set(USER_ID, UserContext.ROLE_USER);
        try {
            List<com.azhukov.agent.api.dto.ActiveAgentDto> agents = agentRuntimeService.listActiveAgents();

            assertThat(agents).hasSize(1);
            assertThat(agents.get(0).sessionId()).isEqualTo(EXISTING_SESSION_ID.toString());
            verify(sessionRepository).findAllByUserIdAndProfile(eq(USER_ID), eq("default"), any());
        } finally {
            UserContext.clear();
        }
    }

    @Test
    void creditsAndInsightsUseCurrentUserScope() {
        UsageTracker.CreditsSummary credits = new UsageTracker.CreditsSummary(42, 2, 1.5);
        InsightsDto insights = new InsightsDto(42, 2, java.util.Map.of("model", 42));
        when(usageTracker.getCreditsSummary(USER_ID)).thenReturn(credits);
        when(usageTracker.getInsights(USER_ID)).thenReturn(insights);
        UserContext.set(USER_ID, UserContext.ROLE_USER);
        try {
            assertThat(agentRuntimeService.getCreditsSummary().totalTokens()).isEqualTo(42);
            assertThat(agentRuntimeService.getInsights()).isEqualTo(insights);
            verify(usageTracker).getCreditsSummary(USER_ID);
            verify(usageTracker).getInsights(USER_ID);
        } finally {
            UserContext.clear();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "cli,private,telegram", "api_server,group,telegram",
        "telegram,,cli", "api_server,,cli", "telegram,private,telegram", "cli,,cli"
    })
    void foregroundTurnUsesCurrentTransportWithoutRewritingStoredOrigin(
            String storedSource, String chatType, String expectedPlatform) {
        var stored = newSessionEntity(EXISTING_SESSION_ID, USER_ID, "Existing");
        stored.setSource(storedSource);
        when(sessionRepository.findById(EXISTING_SESSION_ID)).thenReturn(Optional.of(stored));
        var body = new java.util.HashMap<String, Object>();
        body.put("sessionId", EXISTING_SESSION_ID);
        body.put("userId", USER_ID);
        body.put("message", "deliver");
        if (chatType != null) body.put("chatType", chatType);
        var request = new com.fasterxml.jackson.databind.ObjectMapper().convertValue(body, ChatRequest.class);
        when(agentRuntime.runTurn(any(Session.class), eq("deliver"), eq(List.of()), any()))
            .thenReturn(new TurnResult(List.of(Message.assistant("done", 1)), true, null));

        agentRuntimeService.runTurn(request);

        var captured = ArgumentCaptor.forClass(Session.class);
        verify(agentRuntime).runTurn(captured.capture(), eq("deliver"), eq(List.of()), any());
        assertThat(captured.getValue().getMetadata("platform")).isEqualTo(expectedPlatform);
        assertThat(captured.getValue().userId()).isEqualTo(USER_ID);
        assertThat(stored.getSource()).isEqualTo(storedSource);
    }

    @Test
    void newTelegramForegroundTurnStoresItsActualCreationSource() {
        var created = new java.util.concurrent.atomic.AtomicReference<SessionEntity>();
        when(sessionRepository.save(any(SessionEntity.class))).thenAnswer(call -> {
            SessionEntity entity = call.getArgument(0);
            entity.setId(SESSION_ID);
            created.set(entity);
            return entity;
        });
        var request = new com.fasterxml.jackson.databind.ObjectMapper().convertValue(
            java.util.Map.of("message", "deliver", "userId", USER_ID, "chatType", "private"), ChatRequest.class);
        when(agentRuntime.runTurn(any(Session.class), eq("deliver"), eq(List.of()), any()))
            .thenReturn(new TurnResult(List.of(Message.assistant("done", 1)), true, null));

        agentRuntimeService.runTurn(request);

        assertThat(created.get().getSource()).isEqualTo("telegram");
        var captured = ArgumentCaptor.forClass(Session.class);
        verify(agentRuntime).runTurn(captured.capture(), eq("deliver"), eq(List.of()), any());
        assertThat(captured.getValue().getMetadata("platform")).isEqualTo("telegram");
    }

    private com.azhukov.agent.core.ports.SessionStorePort sessionStorePort() {
        com.azhukov.agent.core.ports.SessionStorePort port = mock(com.azhukov.agent.core.ports.SessionStorePort.class);
        org.mockito.Mockito.lenient().when(port.findById(org.mockito.ArgumentMatchers.any()))
            .thenAnswer(inv -> sessionRepository.findById(inv.getArgument(0)));
        org.mockito.Mockito.lenient().when(port.save(org.mockito.ArgumentMatchers.any()))
            .thenAnswer(inv -> sessionRepository.save(inv.getArgument(0)));
        org.mockito.Mockito.lenient().when(port.findChildSessions(org.mockito.ArgumentMatchers.any()))
            .thenAnswer(inv -> java.util.List.of());
        return port;
    }

}
