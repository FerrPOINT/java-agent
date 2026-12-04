package com.azhukov.agent.api;

import com.azhukov.agent.core.memory.MemoryProvider;
import com.azhukov.agent.core.security.UserContext;
import com.azhukov.agent.core.skill.SkillManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LearningDashboardControllerTest {

    private InMemorySkillManager skillManager;
    private InMemoryMemoryProvider memoryProvider;
    private com.azhukov.agent.service.ProfileSkills profileSkills;
    private com.azhukov.agent.service.ProfileService profiles;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        skillManager = new InMemorySkillManager();
        memoryProvider = new InMemoryMemoryProvider();
        profileSkills = org.mockito.Mockito.mock(com.azhukov.agent.service.ProfileSkills.class);
        profiles = org.mockito.Mockito.mock(com.azhukov.agent.service.ProfileService.class);
        org.mockito.Mockito.when(profiles.knownProfile(org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
        org.mockito.Mockito.when(profiles.isValidProfileName(org.mockito.ArgumentMatchers.anyString()))
            .thenAnswer(invocation -> com.azhukov.agent.core.security.ProfileDatabaseScope.validProfile(invocation.getArgument(0)));
        mockMvc = MockMvcBuilders.standaloneSetup(
            new LearningDashboardController(skillManager, memoryProvider, profileSkills, profiles))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    }

    @AfterEach
    void clearUserContext() {
        UserContext.clear();
    }

    @Test
    void expiredCentralAccessCannotReadLearningGraphOrNode() throws Exception {
        UserContext.setCentral(new com.pdlc.auth.HumanApplicationAccess("human-fixture", "admin",
            java.util.Set.of("java-agent"), 1, true, Instant.now().plusSeconds(60), System.nanoTime() - 1));
        skillManager.saveSkill("debug-skill", "private content");
        mockMvc.perform(get("/api/learning/graph")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/learning/node").param("id", "debug-skill"))
            .andExpect(status().isForbidden());
    }

    @Test
    void namedProfileEditMustNotMutateDefaultSkill() throws Exception {
        UserContext.set("admin", UserContext.ROLE_ADMIN);
        skillManager.saveSkill("default-only", "protected");
        var profileView = org.mockito.Mockito.mock(com.azhukov.agent.service.ProfileSkills.View.class);
        org.mockito.Mockito.when(profileSkills.forProfile("research")).thenReturn(profileView);
        org.mockito.Mockito.when(profileView.getSkillInfoMultiStrategy("default-only"))
            .thenReturn(new SkillManager.SkillLookupResult(null, List.of(), null));
        mockMvc.perform(put("/api/learning/node")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"default-only\",\"content\":\"changed\",\"profile\":\"research\"}"))
            .andExpect(status().is4xxClientError());
        assertThat(skillManager.getSkill("default-only")).isEqualTo("protected");
    }

    @Test
    void namedProfileGraphUsesItsOwnMemoryThroughInterceptor() throws Exception {
        var profileView = org.mockito.Mockito.mock(com.azhukov.agent.service.ProfileSkills.View.class);
        org.mockito.Mockito.when(profileSkills.forProfile("research")).thenReturn(profileView);
        org.mockito.Mockito.when(profileView.listSkills()).thenReturn(List.of());
        UserContext.set("user-a", UserContext.ROLE_USER);
        memoryProvider.store("user-a", "user", "default-only");
        memoryProvider.store("user-a::profile::research", "user", "research-only");
        class Registry extends org.springframework.web.servlet.config.annotation.InterceptorRegistry {
            List<Object> registered() { return getInterceptors(); }
        }
        var registry = new Registry();
        new com.azhukov.agent.config.ProfileRequestScope(new com.azhukov.agent.config.AgentProperties())
            .addInterceptors(registry);
        var scopedMvc = MockMvcBuilders.standaloneSetup(
                new LearningDashboardController(skillManager, memoryProvider, profileSkills, profiles))
            .setControllerAdvice(new GlobalExceptionHandler())
            .addInterceptors(registry.registered().stream()
                .filter(org.springframework.web.servlet.HandlerInterceptor.class::isInstance)
                .map(org.springframework.web.servlet.HandlerInterceptor.class::cast)
                .toArray(org.springframework.web.servlet.HandlerInterceptor[]::new))
            .build();
        scopedMvc.perform(get("/api/learning/graph").param("profile", "research"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.memory[0].body").value("research-only"));
        scopedMvc.perform(get("/api/learning/graph"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.memory[0].body").value("default-only"));
        UserContext.set("admin", UserContext.ROLE_ADMIN);
        memoryProvider.memory.add("default protected");
        memoryProvider.store("user-1::profile::research", "user", "research original");
        scopedMvc.perform(put("/api/learning/node").contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"memory:memory:0\",\"profile\":\"research\",\"content\":\"research changed\"}"))
            .andExpect(status().isOk());
        assertThat(memoryProvider.memory).containsExactly("default protected");
        assertThat(memoryProvider.getRawEntries("user-1::profile::research", "memory")).containsExactly("research changed");
        scopedMvc.perform(delete("/api/learning/node").contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"memory:memory:0\",\"profile\":\"research\"}"))
            .andExpect(status().isOk());
        assertThat(memoryProvider.memory).containsExactly("default protected");
        assertThat(memoryProvider.getRawEntries("user-1::profile::research", "memory")).isEmpty();
        assertThat(com.azhukov.agent.core.security.ProfileDatabaseScope.current()).isNull();
    }

    @Test
    void regularUserCannotMutateLearningNodes() throws Exception {
        UserContext.set("user-a", UserContext.ROLE_USER);
        skillManager.saveSkill("debug-skill", "body");
        memoryProvider.memory.add("private memory");

        mockMvc.perform(put("/api/learning/node")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"debug-skill\",\"content\":\"changed\"}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/learning/node")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"memory:memory:0\"}"))
            .andExpect(status().isForbidden());

        assertThat(skillManager.getSkill("debug-skill")).isEqualTo("body");
        assertThat(memoryProvider.memory).containsExactly("private memory");
    }

    @Test
    void centralAdminLearningGraphUsesOwnMemory() throws Exception {
        UserContext.setCentral(new com.pdlc.auth.HumanApplicationAccess("human-fixture", "admin",
            java.util.Set.of("java-agent"), 1, true, Instant.now().plusSeconds(60),
            System.nanoTime() + 60_000_000_000L));
        memoryProvider.memory.add("default protected");
        memoryProvider.store("human-fixture", "user", "own memory");
        mockMvc.perform(get("/api/learning/graph"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.memory[0].body").value("own memory"));
    }

    @Test
    void regularUserCannotReadOrChangeDefaultUserMemory() throws Exception {
        memoryProvider.memory.add("default-only");
        UserContext.set("user-a", UserContext.ROLE_USER);

        mockMvc.perform(get("/api/learning/graph"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stats.memory_nodes").value(0));
        mockMvc.perform(get("/api/learning/node?id=memory:memory:0"))
            .andExpect(status().isNotFound());

        assertThat(memoryProvider.memory).containsExactly("default-only");
    }

    @Test
    void graphReturnsHermesStarmapShapeFromSkillsAndMemory() throws Exception {
        skillManager.put(new SkillManager.SkillInfo(
            "debug-skill", "content", "Debug helper", "coding", Instant.EPOCH,
            2, 3, Instant.EPOCH, false, "AGENT_CREATED", List.of(), List.of("test-skill"), false, null));
        skillManager.put(new SkillManager.SkillInfo(
            "test-skill", "content", "Test helper", "testing", Instant.EPOCH,
            0, 1, Instant.EPOCH, false, "AGENT_CREATED", List.of(), List.of(), false, null));
        memoryProvider.memory.add("debug-skill should be used for diagnostics");
        memoryProvider.user.add("The user likes focused tests");

        mockMvc.perform(get("/api/learning/graph"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nodes[0].id").value("debug-skill"))
            .andExpect(jsonPath("$.nodes[0].kind").value("skill"))
            .andExpect(jsonPath("$.nodes[0].useCount").value(5))
            .andExpect(jsonPath("$.nodes[2].id").value("memory:memory:0"))
            .andExpect(jsonPath("$.nodes[3].id").value("memory:profile:1"))
            .andExpect(jsonPath("$.edges[0].source").value("debug-skill"))
            .andExpect(jsonPath("$.memory[0].source").value("memory"))
            .andExpect(jsonPath("$.clusters").isArray())
            .andExpect(jsonPath("$.stats.memory_nodes").value(2));
    }

    @Test
    void nodeReturnsSkillOrMemoryContent() throws Exception {
        skillManager.saveSkill("debug-skill", "---\nname: debug-skill\ndescription: Debug\n---\nBody");
        memoryProvider.memory.add("First memory");

        mockMvc.perform(get("/api/learning/node?id=debug-skill"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ok").value(true))
            .andExpect(jsonPath("$.kind").value("skill"))
            .andExpect(jsonPath("$.content").value("---\nname: debug-skill\ndescription: Debug\n---\nBody"));

        mockMvc.perform(get("/api/learning/node?id=memory:memory:0"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.kind").value("memory"))
            .andExpect(jsonPath("$.content").value("First memory"));
    }

    @Test
    void editAndDeleteLearningNodesUseExistingManagers() throws Exception {
        skillManager.saveSkill("debug-skill", "---\nname: debug-skill\ndescription: Debug\n---\nBody");
        memoryProvider.memory.add("Old memory");

        mockMvc.perform(put("/api/learning/node")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"debug-skill\",\"content\":\"---\\nname: debug-skill\\ndescription: Debug\\n---\\nNew body\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ok").value(true));

        assertThat(skillManager.getSkill("debug-skill")).contains("New body");

        mockMvc.perform(put("/api/learning/node")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"memory:memory:0\",\"content\":\"New memory\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("updated memory in MEMORY.md"));

        assertThat(memoryProvider.memory).containsExactly("New memory");

        mockMvc.perform(delete("/api/learning/node")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"debug-skill\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("archived 'debug-skill'"));

        mockMvc.perform(delete("/api/learning/node")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"memory:memory:0\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("deleted memory from MEMORY.md"));

        assertThat(memoryProvider.memory).isEmpty();
    }

    @Test
    void badLearningNodeRequestsReturnStableErrors() throws Exception {
        mockMvc.perform(get("/api/learning/node?id=missing"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.ok").value(false));

        mockMvc.perform(put("/api/learning/node")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"id\":\"memory:memory:0\",\"content\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("empty memory — use delete to remove it"));
    }

    private static final class InMemorySkillManager implements SkillManager {
        private final Map<String, SkillInfo> skills = new LinkedHashMap<>();

        void put(SkillInfo info) {
            skills.put(info.name(), info);
        }

        @Override
        public List<String> listSkillNames() {
            return new ArrayList<>(skills.keySet());
        }

        @Override
        public String getSkill(String name) {
            SkillInfo info = skills.get(name);
            return info != null ? info.content() : null;
        }

        @Override
        public void saveSkill(String name, String content) {
            saveSkill(name, content, com.azhukov.agent.core.skill.WriteOrigin.USER);
        }

        @Override
        public void saveSkill(String name, String content, com.azhukov.agent.core.skill.WriteOrigin origin) {
            skills.put(name, new SkillInfo(name, content, "Skill", "general", Instant.EPOCH,
                0, 0, Instant.EPOCH, false, "AGENT_CREATED", List.of(), List.of(), false, null));
        }

        @Override
        public boolean deleteSkill(String name) {
            return skills.remove(name) != null;
        }

        @Override
        public List<SkillInfo> listSkills() {
            return new ArrayList<>(skills.values());
        }

        @Override
        public SkillLookupResult getSkillInfoMultiStrategy(String name) {
            return new SkillLookupResult(skills.get(name), List.of(), null);
        }

        @Override
        public boolean archiveSkill(String name) {
            SkillInfo info = skills.get(name);
            if (info == null) {
                return false;
            }
            skills.put(name, new SkillInfo(info.name(), info.content(), info.description(), info.category(),
                info.updatedAt(), info.viewCount(), info.manageCount(), info.lastActivityAt(),
                true, info.trustLevel(), info.tags(), info.relatedSkills(), info.disabled(), info.linkedFiles()));
            return true;
        }
    }

    private static final class InMemoryMemoryProvider implements MemoryProvider {
        private final Map<String, List<String>> memoryByUser = new HashMap<>();
        private final Map<String, List<String>> userByUser = new HashMap<>();
        private final List<String> memory = bucket(memoryByUser, com.azhukov.agent.config.AgentProperties.DEFAULT_USER_ID);
        private final List<String> user = bucket(userByUser, com.azhukov.agent.config.AgentProperties.DEFAULT_USER_ID);

        @Override
        public List<String> recall(String userId, String query, int limit) {
            return bucket(memoryByUser, userId).stream().limit(limit).toList();
        }

        @Override
        public void store(String userId, String category, String fact) {
            bucket(memoryByUser, userId).add(fact);
        }

        @Override
        public List<String> getRawEntries(String userId, String target) {
            return new ArrayList<>("user".equals(target)
                ? bucket(userByUser, userId) : bucket(memoryByUser, userId));
        }

        @Override
        public String replace(String userId, String target, String oldText, String newText) {
            List<String> list = "user".equals(target)
                ? bucket(userByUser, userId) : bucket(memoryByUser, userId);
            int index = list.indexOf(oldText);
            if (index < 0) {
                return "not found";
            }
            list.set(index, newText);
            return null;
        }

        @Override
        public String remove(String userId, String target, String oldText) {
            List<String> list = "user".equals(target)
                ? bucket(userByUser, userId) : bucket(memoryByUser, userId);
            return list.remove(oldText) ? null : "not found";
        }

        private static List<String> bucket(Map<String, List<String>> values, String userId) {
            String effectiveUserId = userId == null || userId.isBlank()
                ? com.azhukov.agent.config.AgentProperties.DEFAULT_USER_ID : userId;
            return values.computeIfAbsent(effectiveUserId, ignored -> new ArrayList<>());
        }
    }
}
