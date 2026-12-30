package com.soham.expensetracker.it;

import com.soham.expensetracker.dto.AuthResponse;
import com.soham.expensetracker.repository.IdempotencyKeyRepository;
import com.soham.expensetracker.service.AccountLifecycleService;
import com.soham.expensetracker.service.IdempotencyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Failure and race scenarios for optimistic locking and idempotency (E5), and
 * whole-schema checks for ownership (E7) and account deletion (E11).
 */
class ConcurrencyAndIntegrityIT extends AbstractPostgresIT {

    private static final String TXN = """
            {"type":"OUTGOING","amount":40,"description":"Taxi","date":"2026-08-14"}
            """;

    @Autowired private WebApplicationContext context;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private jakarta.persistence.EntityManager entityManager;
    @Autowired private IdempotencyService idempotencyService;
    @Autowired private AccountLifecycleService accountLifecycleService;
    @MockitoSpyBean private IdempotencyKeyRepository idempotencyKeys;

    private MockMvc mvc;
    private AuthResponse user;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity()).build();
        user = register();
    }

    // ---------------------------------------------------------------- E5: versions

    @Test
    void splitEdit_thatOnlyChangesParticipants_stillInvalidatesOtherEditors() throws Exception {
        String self = selfId(user);
        String ann = create("/api/splits/people", "{\"name\":\"Ann\"}").get("id").asText();
        JsonNode expense = create("/api/splits/expenses", split(self, self, ann, "50", "50", null));
        String url = "/api/splits/expenses/" + expense.get("id").asText();
        long opened = expense.get("version").asLong();

        // Tab 1 changes only who owes what; no column of split_expenses changes.
        Reply first = send(put(url), split(self, self, ann, "10", "90", opened));
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.body().get("version").asLong()).isGreaterThan(opened);

        // Tab 2 still has the old version and must not overwrite tab 1.
        assertThat(send(put(url), split(self, self, ann, "50", "50", opened)).status()).isEqualTo(409);
        assertThat(jdbc.queryForObject("""
                        select share_amount from split_participants
                        where split_expense_id = ?::uuid and person_id = ?::uuid""",
                java.math.BigDecimal.class, expense.get("id").asText(), ann)).isEqualByComparingTo("90");
    }

    @Test
    void confirmingATemplate_returnsTheVersionNeededForTheNextEdit() throws Exception {
        String body = """
                {"domain":"ACTUAL","type":"OUTGOING","amount":5,"description":"Rent","dayOfMonth":1%s}""";
        JsonNode template = create("/api/recurring", body.formatted(""));
        String url = "/api/recurring/" + template.get("id").asText();
        JsonNode confirmed = send(post(url + "/confirm"), "{\"month\":\"2026-08\"}").body();
        Reply edit = send(put(url), body.formatted(
                ",\"isActive\":true,\"version\":" + confirmed.get("version").asLong()));
        assertThat(edit.status()).isEqualTo(200);
    }

    @Test
    void simultaneousRecurringConfirmations_letExactlyOneThrough_M2() throws Exception {
        String body = """
                {"domain":"ACTUAL","type":"OUTGOING","amount":50,"description":"Fiber","dayOfMonth":5}""";
        JsonNode template = create("/api/recurring", body);
        String templateId = template.get("id").asText();
        String url = "/api/recurring/" + templateId + "/confirm";
        List<Reply> replies = race(6, i -> send(post(url), "{\"month\":\"2026-08\"}"));
        assertThat(replies).filteredOn(r -> r.status() == 200).hasSize(1);
        assertThat(replies).filteredOn(r -> r.status() == 409).hasSize(5);
        assertThat(transactionCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from recurring_confirmations where recurring_entry_id = ?::uuid",
                Integer.class, templateId)).isEqualTo(1);
    }

    @Test
    void simultaneousEditsOfTheSameVersion_letExactlyOneThrough() throws Exception {
        JsonNode txn = create("/api/actual/transactions", TXN);
        String url = "/api/actual/transactions/" + txn.get("id").asText();
        List<Reply> replies = race(6, i -> send(put(url), """
                {"type":"OUTGOING","amount":%d,"date":"2026-08-14","version":0}""".formatted(100 + i)));
        assertThat(replies).filteredOn(r -> r.status() == 200).hasSize(1);
        assertThat(replies).filteredOn(r -> r.status() == 409).hasSize(5);
    }

    @Test
    void everyEditableRecord_rejectsAStaleVersion_andKeepsTheFirstEdit() throws Exception {
        String self = selfId(user);
        String category = create("/api/categories", "{\"name\":\"C1\",\"scope\":\"BOTH\"}").get("id").asText();
        create("/api/ideal/months", "{\"month\":\"2026-08\",\"startingIncoming\":1}");
        String ideal = "{\"type\":\"OUTGOING\",\"amount\":%s,\"date\":\"2026-08-02\"%s}";
        String actual = "{\"type\":\"OUTGOING\",\"amount\":%s,\"date\":\"2026-08-02\"%s}";
        String split = "{\"createdByPersonId\":\"" + self + "\",\"totalAmount\":%1$s,\"splitMethod\":\"EQUAL\","
                + "\"date\":\"2026-08-02\",\"participants\":[{\"personId\":\"" + self
                + "\",\"paidAmount\":%1$s}]%2$s}";
        String recurring = "{\"domain\":\"ACTUAL\",\"type\":\"OUTGOING\",\"amount\":%s,\"description\":\"R\","
                + "\"dayOfMonth\":1,\"isActive\":true%s}";
        String month = jdbc.queryForObject("select id from ideal_months where user_id = ?", String.class,
                user.user().id());

        // url of the record, body with %s = changing value and %s = version
        assertStaleRejected("categories/" + category, "{\"name\":\"C%s\",\"scope\":\"BOTH\",\"hidden\":false%s}");
        assertStaleRejected("subcategories/" + create("/api/categories/" + category + "/subcategories",
                "{\"name\":\"S\"}").get("id").asText(), "{\"name\":\"S%s\",\"hidden\":false%s}");
        assertStaleRejected("ideal/months/" + month, "{\"startingIncoming\":%s%s}");
        assertStaleRejected("ideal/transactions/" + idOf("ideal/transactions", ideal), ideal);
        assertStaleRejected("actual/accounts/" + create("/api/actual/accounts",
                "{\"name\":\"A\",\"accountType\":\"BANK\"}").get("id").asText(),
                "{\"name\":\"A\",\"accountType\":\"BANK\",\"startingBalance\":%s,\"archived\":false%s}");
        assertStaleRejected("actual/transactions/" + idOf("actual/transactions", actual), actual);
        assertStaleRejected("splits/people/" + create("/api/splits/people", "{\"name\":\"P\"}").get("id").asText(),
                "{\"name\":\"P%s\",\"archived\":false%s}");
        assertStaleRejected("splits/groups/" + create("/api/splits/groups", "{\"name\":\"G\"}").get("id").asText(),
                "{\"name\":\"G%s\",\"status\":\"ACTIVE\"%s}");
        String settlee = create("/api/splits/people", "{\"name\":\"Settlee\"}").get("id").asText();
        String settlement = "{\"fromPersonId\":\"" + self + "\",\"toPersonId\":\"" + settlee
                + "\",\"amount\":%s,\"date\":\"2026-08-02\"%s}";
        assertStaleRejected("splits/settlements/" + idOf("splits/settlements", settlement), settlement);
        assertStaleRejected("splits/expenses/" + idOf("splits/expenses", split), split);
        assertStaleRejected("recurring/" + idOf("recurring", recurring), recurring);
    }

    /** The spy wraps a Spring proxy, which cannot "call real"; run the same update in the same transaction. */
    private int completeForReal(org.mockito.invocation.InvocationOnMock call) {
        return entityManager.createNativeQuery("""
                        update idempotency_keys set response_status = :status, response_body = :body
                        where user_id = :user and idempotency_key = :key""")
                .setParameter("status", call.getArgument(2)).setParameter("body", call.getArgument(3))
                .setParameter("user", call.getArgument(0)).setParameter("key", call.getArgument(1))
                .executeUpdate();
    }

    private String idOf(String collection, String template) throws Exception {
        return create("/api/" + collection, template.formatted("5", "")).get("id").asText();
    }

    private void assertStaleRejected(String record, String template) throws Exception {
        String url = "/api/" + record;
        Reply first = send(put(url), template.formatted("7", ",\"version\":0"));
        assertThat(first.status()).as("%s %s", record, first.body()).isEqualTo(200);
        assertThat(first.body().get("version").asLong()).as(record).isEqualTo(1);
        assertThat(send(put(url), template.formatted("9", ",\"version\":0")).status()).as(record).isEqualTo(409);
        // Version 1 is still current, so the stale attempt changed nothing.
        assertThat(send(put(url), template.formatted("8", ",\"version\":1")).status()).as(record).isEqualTo(200);
    }

    @Test
    void simultaneousShareEdits_letExactlyOneThrough_andSharesStayWhole() throws Exception {
        String self = selfId(user);
        String ann = create("/api/splits/people", "{\"name\":\"Ann\"}").get("id").asText();
        String id = create("/api/splits/expenses", split(self, self, ann, "50", "50", null)).get("id").asText();
        List<Reply> replies = race(6, i -> send(put("/api/splits/expenses/" + id),
                split(self, self, ann, String.valueOf(10 + i), String.valueOf(90 - i), 0L)));
        assertThat(replies).filteredOn(r -> r.status() == 200).hasSize(1);
        assertThat(replies).filteredOn(r -> r.status() == 409).hasSize(5);
        assertThat(jdbc.queryForObject("select sum(share_amount) from split_participants where split_expense_id = ?::uuid",
                java.math.BigDecimal.class, id)).isEqualByComparingTo("100");
    }

    // ---------------------------------------------------------------- E5: idempotency

    @Test
    void simultaneousRetriesWithOneKey_createOneRow_andNeverFail() throws Exception {
        String key = UUID.randomUUID().toString();
        List<Reply> replies = race(8, i -> send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN));
        assertThat(transactionCount()).isEqualTo(1);
        assertThat(replies).allMatch(r -> r.status() == 201 || r.status() == 409);
        assertThat(send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN).status()).isEqualTo(201);
        assertThat(transactionCount()).isEqualTo(1);
    }

    @Test
    void failureWhileSavingTheKey_neverLeavesADuplicateAfterRetry() throws Exception {
        String key = UUID.randomUUID().toString();
        doThrow(new IllegalStateException("connection lost")).when(idempotencyKeys)
                .markCompleted(any(), any(), anyInt(), any());
        // 500, not 401: the browser signs the user out on a 401.
        assertThat(send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN).status())
                .isEqualTo(500);
        reset(idempotencyKeys);
        // Neither the record nor a pending key may survive: the first would be
        // duplicated by a retry, the second would block it.
        assertThat(transactionCount()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from idempotency_keys where idempotency_key = ?",
                Integer.class, key)).isZero();

        Reply retry = send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN);
        assertThat(retry.status()).isEqualTo(201);
        assertThat(transactionCount()).isEqualTo(1);
    }

    @Test
    void databaseConnectionKilledBeforeCommit_savesNeitherRecordNorKey() throws Exception {
        String key = UUID.randomUUID().toString();
        var killed = new java.util.concurrent.atomic.AtomicBoolean();
        org.mockito.Mockito.doAnswer(call -> {
            Object saved = completeForReal(call);
            // Both rows are written but not committed; now this very connection dies.
            // JdbcTemplate joins the request's transaction, so it can end itself.
            assertThatThrownBy(() -> jdbc.queryForList("select pg_terminate_backend(pg_backend_pid())"));
            killed.set(true);
            return saved;
        }).when(idempotencyKeys).markCompleted(any(), any(), anyInt(), any());
        Reply lost = send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN);
        reset(idempotencyKeys);
        assertThat(killed).as("reached the point just before commit").isTrue();
        assertThat(lost.status()).isEqualTo(500);
        assertThat(transactionCount()).isZero();
        assertThat(send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN).status()).isEqualTo(201);
        assertThat(transactionCount()).isEqualTo(1);
    }

    @Test
    void retryWhileTheFirstIsStillRunning_waits_thenGetsAConflict_andCreatesNothing() throws Exception {
        String key = UUID.randomUUID().toString();
        var saving = new java.util.concurrent.CountDownLatch(1);
        var finish = new java.util.concurrent.CountDownLatch(1);
        org.mockito.Mockito.doAnswer(call -> {
            saving.countDown();
            finish.await();
            return completeForReal(call);
        }).when(idempotencyKeys).markCompleted(any(), any(), anyInt(), any());
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<Reply> slow = pool.submit(() ->
                    send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN));
            saving.await();
            Reply retry = send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN);
            finish.countDown();
            assertThat(retry.status()).isEqualTo(409);
            assertThat(retry.body().get("message").asText()).contains("already in progress");
            assertThat(slow.get().status()).isEqualTo(201);
        } finally {
            finish.countDown();
            reset(idempotencyKeys);
        }
        assertThat(transactionCount()).isEqualTo(1);
    }

    @Test
    void rejectedRequest_rollsBackItsPartialWork_andFreesTheKey() throws Exception {
        String key = UUID.randomUUID().toString();
        String ann = create("/api/splits/people", "{\"name\":\"Ann\"}").get("id").asText();
        // The group row is written before the unknown second member is found.
        Reply bad = send(post("/api/splits/groups").header("Idempotency-Key", key),
                "{\"name\":\"Half\",\"memberPersonIds\":[\"%s\",\"%s\"]}".formatted(ann, UUID.randomUUID()));
        assertThat(bad.status()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from split_groups where user_id = ?", Integer.class,
                user.user().id())).isZero();
        assertThat(send(post("/api/splits/groups").header("Idempotency-Key", key), "{\"name\":\"Whole\"}").status())
                .isEqualTo(201);
    }

    @Test
    void expiredKeysOfAnyUser_areRemovedEventually() throws Exception {
        UUID stale = UUID.randomUUID();
        jdbc.update("""
                insert into idempotency_keys (id, user_id, idempotency_key, method, path, request_hash,
                                              response_status, expires_at)
                values (?, ?, 'old', 'POST', '/x', 'h', 201, now() - interval '1 day')""", stale, user.user().id());
        // Normally at most once an hour per process.
        ReflectionTestUtils.setField(idempotencyService, "nextPurgeNanos", new AtomicLong(System.nanoTime()));
        user = register();
        send(post("/api/actual/transactions").header("Idempotency-Key", UUID.randomUUID().toString()), TXN);
        assertThat(jdbc.queryForObject("select count(*) from idempotency_keys where id = ?", Integer.class, stale))
                .isZero();
    }

    @Test
    void sameKeyFromTwoUsers_isIndependent() throws Exception {
        String key = UUID.randomUUID().toString();
        Reply a = send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN);
        user = register();
        Reply b = send(post("/api/actual/transactions").header("Idempotency-Key", key), TXN);
        assertThat(b.status()).isEqualTo(201);
        assertThat(b.body().get("id")).isNotEqualTo(a.body().get("id"));
    }

    // ---------------------------------------------------------------- E7

    @Test
    void everyForeignKeyBetweenOwnedTables_carriesTheOwner() {
        List<String> unsafe = jdbc.queryForList("""
                select c.conrelid::regclass || '.' || c.conname
                from pg_constraint c
                where c.contype = 'f' and c.connamespace = 'public'::regnamespace
                  and c.confrelid <> 'users'::regclass
                  and array_length(c.conkey, 1) < 2
                  -- a subcategory has no user_id: its category is its owner
                  and c.conrelid <> 'subcategories'::regclass
                """, String.class);
        assertThat(unsafe).isEmpty();
    }

    @Test
    void splitTables_rejectAnotherUsersRows_inSql() throws Exception {
        String mine = selfId(user);
        String expense = create("/api/splits/expenses", split(mine, mine, null, null, null, null)).get("id").asText();
        AuthResponse other = register();
        String theirs = selfId(other);
        assertThatThrownBy(() -> jdbc.update("""
                insert into split_participants (user_id, split_expense_id, person_id, share_amount)
                values (?, ?::uuid, ?::uuid, 1)""", user.user().id(), expense, theirs))
                .hasMessageContaining("fk_split_participants_user_person");
        assertThatThrownBy(() -> jdbc.update("""
                insert into settlements (user_id, from_person_id, to_person_id, amount, settlement_date)
                values (?, ?::uuid, ?::uuid, 1, current_date)""", user.user().id(), mine, theirs))
                .hasMessageContaining("fk_settlements_user_to_person");
        assertThatThrownBy(() -> jdbc.update("update split_participants set user_id = ? where split_expense_id = ?::uuid",
                other.user().id(), expense)).hasMessageContaining("fk_split_participants");
    }

    // ---------------------------------------------------------------- E11

    @Test
    void deletingAnAccount_leavesNoRowInAnyTable_andRollsBackAsAWhole() throws Exception {
        String self = selfId(user);
        String ann = create("/api/splits/people", "{\"name\":\"Ann\"}").get("id").asText();
        create("/api/splits/groups", "{\"name\":\"G\",\"memberPersonIds\":[\"%s\"]}".formatted(ann));
        create("/api/splits/expenses", split(self, self, ann, "50", "50", null));
        send(post("/api/actual/transactions").header("Idempotency-Key", "k"), TXN);

        List<String> owned = jdbc.queryForList("""
                select table_name from information_schema.columns
                where table_schema = 'public' and column_name = 'user_id'""", String.class);
        assertThat(owned).hasSizeGreaterThanOrEqualTo(14);

        // A row the service does not know about must abort everything, not half of it.
        jdbc.execute("create table it_blocker (user_id uuid references users(id))");
        try {
            jdbc.update("insert into it_blocker values (?)", user.user().id());
            assertThatThrownBy(() -> accountLifecycleService.deleteAccount(user.user().id()));
            assertThat(transactionCount()).isEqualTo(1);
        } finally {
            jdbc.execute("drop table it_blocker");
        }

        assertThat(send(delete("/api/auth/me"), null).status()).isEqualTo(204);
        for (String table : owned) {
            assertThat(jdbc.queryForObject("select count(*) from " + table + " where user_id = ?",
                    Integer.class, user.user().id())).as(table).isZero();
        }
        assertThat(jdbc.queryForObject("""
                select count(*) from subcategories s
                where not exists (select 1 from categories c where c.id = s.category_id)""", Integer.class)).isZero();
    }

    @Test
    void export_includesVeryOldEntries_andHowASplitWasDivided() throws Exception {
        create("/api/actual/transactions", """
                {"type":"OUTGOING","amount":7,"description":"Heirloom","date":"1899-12-31"}""");
        String self = selfId(user);
        create("/api/splits/expenses", """
                {"createdByPersonId":"%1$s","description":"P","totalAmount":10,"splitMethod":"PERCENTAGE",
                 "date":"2026-08-11","participants":[{"personId":"%1$s","paidAmount":10,"shareValue":100}]}"""
                .formatted(self));
        String csv = mvc.perform(get("/api/export/csv").header("Authorization", "Bearer " + user.token()))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv).contains("Heirloom").contains("percentage=100");
    }

    // ---------------------------------------------------------------- helpers

    private record Reply(int status, JsonNode body) {
    }

    private interface Attempt {
        Reply run(int index) throws Exception;
    }

    private List<Reply> race(int threads, Attempt attempt) throws Exception {
        CyclicBarrier start = new CyclicBarrier(threads);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Callable<Reply>> calls = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                int index = i;
                calls.add(() -> {
                    start.await();
                    return attempt.run(index);
                });
            }
            List<Reply> replies = new ArrayList<>();
            for (Future<Reply> f : pool.invokeAll(calls)) {
                replies.add(f.get());
            }
            return replies;
        }
    }

    private Reply send(MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header("Authorization", "Bearer " + user.token());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var response = mvc.perform(request).andReturn().getResponse();
        String text = response.getContentAsString();
        return new Reply(response.getStatus(), text.isEmpty() ? null : json.readTree(text));
    }

    private JsonNode create(String url, String body) throws Exception {
        Reply reply = send(post(url), body);
        assertThat(reply.status()).as("%s -> %s", url, reply.body()).isEqualTo(201);
        return reply.body();
    }

    private static String split(String creator, String a, String b, String shareA, String shareB, Long version) {
        String participants = b == null
                ? "{\"personId\":\"%s\",\"paidAmount\":100}".formatted(a)
                : """
                {"personId":"%s","paidAmount":100,"shareValue":%s},{"personId":"%s","paidAmount":0,"shareValue":%s}"""
                .formatted(a, shareA, b, shareB);
        return """
                {"createdByPersonId":"%s","description":"D","totalAmount":100,"splitMethod":"%s",
                 "date":"2026-08-11","participants":[%s]%s}"""
                .formatted(creator, b == null ? "EQUAL" : "EXACT", participants,
                        version == null ? "" : ",\"version\":" + version);
    }

    private int transactionCount() {
        return jdbc.queryForObject("select count(*) from actual_transactions where user_id = ?",
                Integer.class, user.user().id());
    }

    private String selfId(AuthResponse owner) {
        return jdbc.queryForObject("select id from people where user_id = ? and is_self", String.class,
                owner.user().id());
    }

    private AuthResponse register() throws Exception {
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"c-%s@test.local","password":"Password123!","displayName":"Tester"}"""
                        .formatted(UUID.randomUUID())))
                .andReturn().getResponse().getContentAsString();
        return json.treeToValue(json.readTree(body), AuthResponse.class);
    }
}
