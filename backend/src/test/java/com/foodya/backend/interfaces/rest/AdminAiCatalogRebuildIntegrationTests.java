package com.foodya.backend.interfaces.rest;

import com.foodya.backend.application.ports.out.TokenPort;
import com.foodya.backend.domain.entities.UserAccount;
import com.foodya.backend.domain.value_objects.UserRole;
import com.foodya.backend.domain.value_objects.UserStatus;
import com.foodya.backend.infrastructure.mapper.UserAccountMapper;
import com.foodya.backend.infrastructure.persistence.models.UserAccountPersistenceModel;
import com.foodya.backend.infrastructure.repository.UserAccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The administrative rebuild is asynchronous by contract: it answers 202 with a job identifier
 * and never runs the index maintenance on the caller's thread.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAiCatalogRebuildIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private TokenPort tokenService;

    @AfterEach
    void removeTestUsers() {
        for (String username : new String[] {"admin-rebuild", "customer-rebuild"}) {
            userAccountRepository.findByUsername(username).ifPresent(userAccountRepository::delete);
        }
    }

    @Test
    void adminReceivesAcceptedWithAJobIdentifier() throws Exception {
        UserAccount admin = seedUser("admin-rebuild", UserRole.ADMIN);
        String token = tokenService.issueAccessToken(admin, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/admin/ai/rebuild-catalog-embeddings")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"));
    }

    @Test
    void nonAdminCannotTriggerARebuild() throws Exception {
        UserAccount customer = seedUser("customer-rebuild", UserRole.CUSTOMER);
        String token = tokenService.issueAccessToken(customer, UUID.randomUUID().toString());

        mockMvc.perform(post("/api/v1/admin/ai/rebuild-catalog-embeddings")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousCallerIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/admin/ai/rebuild-catalog-embeddings"))
                .andExpect(status().isUnauthorized());
    }

    private UserAccount seedUser(String stem, UserRole role) {
        UserAccountPersistenceModel user = new UserAccountPersistenceModel();
        user.setUsername(stem);
        user.setEmail(stem + "@test.local");
        user.setPhoneNumber("+8490" + Math.abs(stem.hashCode() % 10000000));
        user.setFullName(stem);
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash("$2a$10$abcdefghijklmnopqrstuv");
        return new UserAccountMapper().toDomain(userAccountRepository.save(user));
    }
}
