package com.soham.expensetracker.it;

import com.soham.expensetracker.dto.AuthResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full Spring Security + MockMvc + PostgreSQL integration tests covering
 * security rules (E2), optimistic locking & idempotency keys (E5), health
 * probes (E6), and account deletion & CSV export (E11).
 */
class SecurityAndWorkflowsIT extends AbstractPostgresIT {

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void healthEndpoints_allowPublicAccess_andReportDatabaseReadiness() throws Exception {
        mockMvc.perform(get("/api/health/live"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.probe").value("liveness"));

        mockMvc.perform(get("/api/health/ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.database").value("UP"));

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.probe").value("liveness"));
    }

    @Test
    void protectedRoutes_rejectUnauthenticated_andIsolateUsers() throws Exception {
        mockMvc.perform(get("/api/actual/accounts")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/export/csv")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/auth/me")).andExpect(status().isUnauthorized());

        AuthResponse userA = registerUser("iso-a-" + UUID.randomUUID() + "@test.local", "User A");
        AuthResponse userB = registerUser("iso-b-" + UUID.randomUUID() + "@test.local", "User B");

        MvcResult created = mockMvc.perform(post("/api/actual/accounts")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"A Vault","accountType":"BANK","startingBalance":500}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String accountId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/actual/accounts/" + accountId)
                        .header("Authorization", "Bearer " + userB.token()))
                .andExpect(status().isNotFound());
    }

    @Test
    void optimisticLocking_returns409OnStaleVersionUpdate() throws Exception {
        AuthResponse auth = registerUser("lock-" + UUID.randomUUID() + "@test.local", "Lock User");

        MvcResult created = mockMvc.perform(post("/api/actual/accounts")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Checking","accountType":"BANK","startingBalance":1000}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();

        String accountId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

        // Tab 1 saves cleanly with version 0 -> bumps version to 1
        mockMvc.perform(put("/api/actual/accounts/" + accountId)
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Checking Updated","accountType":"BANK","startingBalance":1500,"archived":false,"version":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));

        // Tab 2 submits stale version 0 -> must fail with 409 Conflict instead of overwriting Tab 1
        mockMvc.perform(put("/api/actual/accounts/" + accountId)
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Stale Tab 2","accountType":"BANK","startingBalance":999,"archived":false,"version":0}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void idempotencyKey_replaysDuplicatePost_rejectsMismatchedBody_andReleasesOnValidationFailure() throws Exception {
        AuthResponse auth = registerUser("idem-" + UUID.randomUUID() + "@test.local", "Idem User");
        String key = "key-" + UUID.randomUUID();
        String validBody = """
                {"type":"OUTGOING","amount":125.50,"description":"Coffee","date":"2026-08-14"}
                """;

        // Failed 400 validation must NOT poison the key
        String badKey = "bad-" + UUID.randomUUID();
        mockMvc.perform(post("/api/actual/transactions")
                        .header("Authorization", "Bearer " + auth.token())
                        .header("Idempotency-Key", badKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"OUTGOING","amount":-10,"date":"2026-08-14"}
                                """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/actual/transactions")
                        .header("Authorization", "Bearer " + auth.token())
                        .header("Idempotency-Key", badKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isCreated());

        // First POST with key succeeds
        MvcResult first = mockMvc.perform(post("/api/actual/transactions")
                        .header("Authorization", "Bearer " + auth.token())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isCreated())
                .andReturn();
        String createdId = objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asText();

        // Identical retry replays exact response without inserting a second DB row
        MvcResult replay = mockMvc.perform(post("/api/actual/transactions")
                        .header("Authorization", "Bearer " + auth.token())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andReturn();
        assertThat(objectMapper.readTree(replay.getResponse().getContentAsString()).get("id").asText())
                .isEqualTo(createdId);

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM actual_transactions WHERE user_id = ?",
                Integer.class, auth.user().id());
        assertThat(rowCount).isEqualTo(2); // 1 from badKey retry + 1 from key (not 3!)

        // Same key with DIFFERENT payload returns 409 Conflict
        mockMvc.perform(post("/api/actual/transactions")
                        .header("Authorization", "Bearer " + auth.token())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"OUTGOING","amount":999.00,"description":"Different","date":"2026-08-14"}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void exportCsv_isUserScoped_andDeleteAccount_removesAllUserDataSafely() throws Exception {
        AuthResponse userA = registerUser("del-a-" + UUID.randomUUID() + "@test.local", "Delete Me");
        AuthResponse userB = registerUser("keep-b-" + UUID.randomUUID() + "@test.local", "Keep Me");

        // Populate User B record to ensure zero leakage and zero collateral deletion
        mockMvc.perform(post("/api/actual/accounts")
                        .header("Authorization", "Bearer " + userB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"UserB SECRET VAULT","accountType":"BANK","startingBalance":7777}
                                """))
                .andExpect(status().isCreated());

        // Populate User A across Ideal, Actual, Splits, Settlements, Recurring, Categories
        MvcResult acctRes = mockMvc.perform(post("/api/actual/accounts")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"UserA HDFC","accountType":"BANK","startingBalance":5000}
                                """))
                .andExpect(status().isCreated()).andReturn();
        String acctId = objectMapper.readTree(acctRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult actualRes = mockMvc.perform(post("/api/actual/transactions")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"OUTGOING","amount":450,"accountId":"%s","description":"A Dinner","date":"2026-08-10"}
                                """.formatted(acctId)))
                .andExpect(status().isCreated()).andReturn();
        String actualTxnId = objectMapper.readTree(actualRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/ideal/months")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"month":"2026-08","startingIncoming":20000}
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/ideal/transactions")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"OUTGOING","amount":300,"description":"Planned Snack","date":"2026-08-10"}
                                """))
                .andExpect(status().isCreated());

        String selfId = jdbcTemplate.queryForObject(
                "SELECT id FROM people WHERE user_id = ? AND is_self = true", String.class, userA.user().id());
        MvcResult friendRes = mockMvc.perform(post("/api/splits/people")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Friend Ravi"}
                                """))
                .andExpect(status().isCreated()).andReturn();
        String friendId = objectMapper.readTree(friendRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult groupRes = mockMvc.perform(post("/api/splits/groups")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Goa Group","memberPersonIds":["%s","%s"]}
                                """.formatted(selfId, friendId)))
                .andExpect(status().isCreated()).andReturn();
        String groupId = objectMapper.readTree(groupRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/splits/expenses")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "groupId":"%s",
                                  "createdByPersonId":"%s",
                                  "description":"Cab",
                                  "totalAmount":600,
                                  "splitMethod":"EQUAL",
                                  "date":"2026-08-11",
                                  "participants":[
                                    {"personId":"%s","paidAmount":600},
                                    {"personId":"%s","paidAmount":0}
                                  ]
                                }
                                """.formatted(groupId, selfId, selfId, friendId)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/splits/settlements")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromPersonId":"%s","toPersonId":"%s","amount":150,"date":"2026-08-12","actualTransactionId":"%s"}
                                """.formatted(friendId, selfId, actualTxnId)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/recurring")
                        .header("Authorization", "Bearer " + userA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"domain":"ACTUAL","type":"OUTGOING","amount":500,"accountId":"%s","description":"Internet","dayOfMonth":5}
                                """.formatted(acctId)))
                .andExpect(status().isCreated());

        // E11 Export CSV as User A: includes all domains and NEVER contains User B data
        MvcResult csvRes = mockMvc.perform(get("/api/export/csv")
                        .header("Authorization", "Bearer " + userA.token()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("expense-tracker-export.csv")))
                .andReturn();
        String csv = csvRes.getResponse().getContentAsString();
        assertThat(csv)
                .contains("UserA HDFC")
                .contains("A Dinner")
                .contains("Planned Snack")
                .contains("Friend Ravi")
                .contains("Goa Group")
                .contains("SPLIT_PARTICIPANT")
                .contains("SETTLEMENT")
                .contains("RECURRING_TEMPLATE")
                .doesNotContain("UserB SECRET VAULT");

        // E11 Account Deletion: removes User A & all dependent rows cleanly, invalidates JWT
        mockMvc.perform(delete("/api/auth/me")
                        .header("Authorization", "Bearer " + userA.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + userA.token()))
                .andExpect(status().isUnauthorized());

        Integer userARemaining = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM users WHERE id = ?", Integer.class, userA.user().id());
        Integer userBAccounts = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM accounts WHERE user_id = ?", Integer.class, userB.user().id());
        assertThat(userARemaining).isZero();
        assertThat(userBAccounts).isEqualTo(1);
    }

    private AuthResponse registerUser(String email, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"Password123!","displayName":"%s"}
                                """.formatted(email, name)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode node = objectMapper.readTree(res.getResponse().getContentAsString());
        return objectMapper.treeToValue(node, AuthResponse.class);
    }
}
