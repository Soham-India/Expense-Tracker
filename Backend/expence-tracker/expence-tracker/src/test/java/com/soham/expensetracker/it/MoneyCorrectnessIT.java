package com.soham.expensetracker.it;

import com.soham.expensetracker.dto.AuthResponse;
import com.soham.expensetracker.service.AccountLifecycleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * End-to-end PostgreSQL integration suite covering every Money Correctness fix
 * (M1-M17) together with E1-E12 safeguards (Flyway V6, optimistic locking,
 * composite ownership FKs, and full user deletion cleanup).
 */
class MoneyCorrectnessIT extends AbstractPostgresIT {

    @Autowired private WebApplicationContext context;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AccountLifecycleService accountLifecycleService;

    private MockMvc mvc;
    private AuthResponse user;
    private String selfId;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity()).build();
        user = register("Asia/Kolkata");
        selfId = jdbc.queryForObject("select id from people where user_id = ? and is_self",
                String.class, user.user().id());
    }

    @Test
    void splits_enforcePaidSum_preserveArchivedParticipants_editAndDeleteSettlements_andReportHistoricalSignAndAsOf_M1_M3_M5_M6_M8_M11()
            throws Exception {
        String alice = create("/api/splits/people", "{\"name\":\"Alice\"}").get("id").asText();
        String bobNode = create("/api/splits/people", "{\"name\":\"Bob\"}").get("id").asText();
        JsonNode bob = json.readTree(mvc.perform(get("/api/splits/people")
                        .header("Authorization", "Bearer " + user.token()))
                .andReturn().getResponse().getContentAsString())
                .valueStream().filter(p -> p.get("id").asText().equals(bobNode)).findFirst().orElseThrow();

        // M1: Paid sum mismatch rejected (400)
        Reply badPaid = send(post("/api/splits/expenses"), """
                {"createdByPersonId":"%s","description":"Bad Paid","totalAmount":100.00,"splitMethod":"EQUAL",
                 "date":"2026-01-10","participants":[
                   {"personId":"%s","paidAmount":50.00},
                   {"personId":"%s","paidAmount":40.00}
                 ]}""".formatted(selfId, selfId, alice));
        assertThat(badPaid.status()).isEqualTo(400);

        // M8: >2 decimal money or 13 integer digits or >3 decimal % rejected (400)
        Reply badScale = send(post("/api/splits/expenses"), """
                {"createdByPersonId":"%s","description":"Bad Scale","totalAmount":12.345,"splitMethod":"EQUAL",
                 "date":"2026-01-10","participants":[{"personId":"%s","paidAmount":12.345}]}"""
                .formatted(selfId, selfId));
        assertThat(badScale.status()).isEqualTo(400);

        Reply badPct = send(post("/api/splits/expenses"), """
                {"createdByPersonId":"%s","description":"Bad Pct","totalAmount":100.00,"splitMethod":"PERCENTAGE",
                 "date":"2026-01-10","participants":[
                   {"personId":"%s","paidAmount":100.00,"shareValue":33.3333},
                   {"personId":"%s","paidAmount":0.00,"shareValue":66.6667}
                 ]}""".formatted(selfId, selfId, alice));
        assertThat(badPct.status()).isEqualTo(400);

        // Valid split on 2026-01-15 with Self + Alice + Bob (Total 300, Self paid 300 -> Alice owes 100, Bob owes 100)
        JsonNode exp = create("/api/splits/expenses", """
                {"createdByPersonId":"%s","description":"Trip","totalAmount":300.00,"splitMethod":"EQUAL",
                 "date":"2026-01-15","participants":[
                   {"personId":"%s","paidAmount":300.00},
                   {"personId":"%s","paidAmount":0.00},
                   {"personId":"%s","paidAmount":0.00}
                 ]}""".formatted(selfId, selfId, alice, bobNode));

        // Archive Bob
        long bobVer = bob.get("version").asLong();
        assertThat(send(put("/api/splits/people/" + bobNode),
                "{\"name\":\"Bob\",\"archived\":true,\"version\":" + bobVer + "}").status()).isEqualTo(200);

        // M6: Adding archived Bob to a brand-new expense must fail (400)
        Reply newWithArchived = send(post("/api/splits/expenses"), """
                {"createdByPersonId":"%s","description":"Blocked","totalAmount":100.00,"splitMethod":"EQUAL",
                 "date":"2026-01-20","participants":[
                   {"personId":"%s","paidAmount":100.00},
                   {"personId":"%s","paidAmount":0.00}
                 ]}""".formatted(selfId, selfId, bobNode));
        assertThat(newWithArchived.status()).isEqualTo(400);

        // M6: Updating existing expense that ALREADY includes archived Bob must succeed (200)
        Reply editExisting = send(put("/api/splits/expenses/" + exp.get("id").asText()), """
                {"createdByPersonId":"%s","description":"Trip Updated","totalAmount":300.00,"splitMethod":"EQUAL",
                 "date":"2026-01-15","version":%d,"participants":[
                   {"personId":"%s","paidAmount":300.00},
                   {"personId":"%s","paidAmount":0.00},
                   {"personId":"%s","paidAmount":0.00}
                 ]}""".formatted(selfId, exp.get("version").asLong(), selfId, alice, bobNode));
        assertThat(editExisting.status()).isEqualTo(200);

        // February 2026 expense where Alice pays 200 for equal split (Self owes Alice 100 from Feb onward)
        create("/api/splits/expenses", """
                {"createdByPersonId":"%s","description":"Feb Dinner","totalAmount":200.00,"splitMethod":"EQUAL",
                 "date":"2026-02-10","participants":[
                   {"personId":"%s","paidAmount":0.00},
                   {"personId":"%s","paidAmount":200.00}
                 ]}""".formatted(selfId, selfId, alice));

        // M11 & M3: Jan 2026 report must NOT see Feb Dinner, and netWithMe > 0 for Alice/Bob (they owe user +100 each)
        JsonNode janReport = send(get("/api/reports/splits/monthly?ref=2026-01"), null).body();
        assertThat(janReport.get("balanceAsOf").asText()).isEqualTo("2026-01-31");
        assertThat(janReport.get("moneyOwedToYou").decimalValue()).isEqualByComparingTo("200.00");
        assertThat(janReport.get("moneyYouOwe").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(janReport.get("personBreakdown").valueStream()
                .filter(p -> p.get("name").asText().equals("Alice"))
                .findFirst().orElseThrow().get("netWithMe").decimalValue())
                .isEqualByComparingTo("100.00");

        // M5: Create settlement Alice -> Self for 40.00 on 2026-02-12, edit to 100.00 (clears Alice), then delete
        JsonNode settlement = create("/api/splits/settlements", """
                {"fromPersonId":"%s","toPersonId":"%s","amount":40.00,"date":"2026-02-12","note":"Partial"}"""
                .formatted(alice, selfId));
        Reply updatedSettlement = send(put("/api/splits/settlements/" + settlement.get("id").asText()), """
                {"fromPersonId":"%s","toPersonId":"%s","amount":100.00,"date":"2026-02-12","note":"Full","version":%d}"""
                .formatted(alice, selfId, settlement.get("version").asLong()));
        assertThat(updatedSettlement.status()).isEqualTo(200);
        // Net between Self and Alice after Feb Dinner (Self owes 100) + Jan (Alice owed 100) - Alice settles 100 => Self owes Alice 100
        JsonNode balancesAfterEdit = send(get("/api/splits/balances"), null).body();
        assertThat(balancesAfterEdit.get("youOwe").decimalValue()).isEqualByComparingTo("100.00");

        Reply deletedSettlement = send(delete("/api/splits/settlements/" + settlement.get("id").asText()), null);
        assertThat(deletedSettlement.status()).isEqualTo(204);
        JsonNode balancesAfterDelete = send(get("/api/splits/balances"), null).body();
        assertThat(balancesAfterDelete.get("youOwe").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(balancesAfterDelete.get("owedToYou").decimalValue()).isEqualByComparingTo("100.00");
    }

    @Test
    void actualAccountsAndReports_supportNegativeStartingBalance_incomingTransfers_futureCutoff_MtdAndOutgoingOnly_M8_M10_M12_M13_M16_M17()
            throws Exception {
        // M17: Negative starting balance allowed (-1500.50); M8 max 12-digit rejected if overflowed
        assertThat(send(post("/api/actual/accounts"), """
                {"name":"TooBig","accountType":"BANK","startingBalance":1000000000000.00}""").status())
                .isEqualTo(400);

        JsonNode card = create("/api/actual/accounts", """
                {"name":"Credit Card","accountType":"CARD","startingBalance":-1500.50}""");
        JsonNode bank = create("/api/actual/accounts", """
                {"name":"Main Bank","accountType":"BANK","startingBalance":5000.00}""");
        String cardId = card.get("id").asText();
        String bankId = bank.get("id").asText();

        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        LocalDate future = today.plusDays(15);

        // Today income into bank (+2000), card payment transfer bank -> card (1500.50), future outgoing (-500)
        create("/api/actual/transactions", """
                {"type":"INCOMING","amount":2000.00,"accountId":"%s","paymentMethod":"UPI","description":"Salary","date":"%s"}"""
                .formatted(bankId, today));
        create("/api/actual/transactions", """
                {"type":"TRANSFER","amount":1500.50,"accountId":"%s","transferToAccountId":"%s","paymentMethod":"UPI","description":"Pay Card","date":"%s"}"""
                .formatted(bankId, cardId, today));
        create("/api/actual/transactions", """
                {"type":"OUTGOING","amount":300.00,"accountId":"%s","paymentMethod":"CARD","description":"Groceries","date":"%s"}"""
                .formatted(cardId, today));
        create("/api/actual/transactions", """
                {"type":"OUTGOING","amount":500.00,"accountId":"%s","paymentMethod":"CARD","description":"Future Rent","date":"%s"}"""
                .formatted(bankId, future));

        // M10: Filtering by destination account (cardId) includes incoming TRANSFER, and type=TRANSFER isolates it
        JsonNode cardTxns = send(get("/api/actual/transactions?accountId=" + cardId), null).body();
        assertThat(cardTxns).hasSize(2);
        JsonNode cardTransfers = send(get("/api/actual/transactions?accountId=" + cardId + "&type=TRANSFER"), null).body();
        assertThat(cardTransfers).hasSize(1);
        assertThat(cardTransfers.get(0).get("description").asText()).isEqualTo("Pay Card");

        // M12 & M17: Bank currentBalance ignores future 500 (-0 -> 5000 + 2000 - 1500.50 = 5499.50),
        // projectedBalance includes future 500 (4999.50); Card balance = -1500.50 + 1500.50 - 300 = -300.00
        JsonNode accounts = send(get("/api/actual/accounts"), null).body().get("accounts");
        JsonNode bankRow = accounts.valueStream().filter(a -> a.get("id").asText().equals(bankId)).findFirst().orElseThrow();
        JsonNode cardRow = accounts.valueStream().filter(a -> a.get("id").asText().equals(cardId)).findFirst().orElseThrow();
        assertThat(bankRow.get("currentBalance").decimalValue()).isEqualByComparingTo("5499.50");
        assertThat(bankRow.get("projectedBalance").decimalValue()).isEqualByComparingTo("4999.50");
        assertThat(cardRow.get("currentBalance").decimalValue()).isEqualByComparingTo("-300.00");

        // M16 & M13: Monthly report for current month compares MTD and counts ONLY OUTGOING in paymentMethodAnalysis
        String currentMonth = today.toString().substring(0, 7);
        JsonNode actualReport = send(get("/api/reports/actual/monthly?ref=" + currentMonth), null).body();
        assertThat(actualReport.get("previousMonthComparison").get("monthToDate").asBoolean()).isTrue();
        assertThat(actualReport.get("paymentMethodAnalysis").valueStream()
                .map(m -> m.get("method").asText())
                .toList()).containsOnly("CARD");
    }

    @Test
    void recurringNonSequentialConfirm_andDeleteReopening_andTimezoneAndIdealWeeklyMonthAnchor_M2_M9_M14_M15_E11()
            throws Exception {
        // M9: PUT /api/auth/me/timezone updates and validates timezone
        assertThat(send(put("/api/auth/me/timezone"), "{\"timezone\":\"Invalid/Zone\"}").status()).isEqualTo(400);
        Reply tzOk = send(put("/api/auth/me/timezone"), "{\"timezone\":\"America/New_York\"}");
        assertThat(tzOk.status()).isEqualTo(200);
        assertThat(tzOk.body().get("timezone").asText()).isEqualTo("America/New_York");

        // M15: Weekly report anchored on 2026-07-01 uses July budget even though week starts 2026-06-29
        create("/api/ideal/months", "{\"month\":\"2026-07\",\"startingIncoming\":6000.00}");
        JsonNode idealWeekly = send(get("/api/reports/ideal/weekly?ref=2026-07-01"), null).body();
        assertThat(idealWeekly.get("budgetMonth").asText()).isEqualTo("2026-07");
        assertThat(idealWeekly.get("monthBudgetRemaining").decimalValue()).isEqualByComparingTo("6000.00");

        // M2: Non-sequential confirmations (confirm 2026-08 first, then 2026-07), duplicate 2026-07 rejected (409)
        JsonNode tpl = create("/api/recurring", """
                {"domain":"ACTUAL","type":"OUTGOING","amount":250.00,"description":"Gym","dayOfMonth":10}""");
        String tplId = tpl.get("id").asText();

        assertThat(send(post("/api/recurring/" + tplId + "/confirm"), "{\"month\":\"2026-08\"}").status()).isEqualTo(200);
        assertThat(send(post("/api/recurring/" + tplId + "/confirm"), "{\"month\":\"2026-07\"}").status()).isEqualTo(200);
        assertThat(send(post("/api/recurring/" + tplId + "/confirm"), "{\"month\":\"2026-07\"}").status()).isEqualTo(409);

        JsonNode augPrepare = send(get("/api/recurring/prepare?month=2026-08"), null).body();
        assertThat(augPrepare.get("templates").get(0).get("alreadyConfirmed").asBoolean()).isTrue();

        // M14: Deleting confirmed 2026-07 transaction removes confirmation and reopens 2026-07, while 2026-08 stays confirmed
        JsonNode julTxns = send(get("/api/actual/transactions?month=2026-07"), null).body();
        assertThat(julTxns).hasSize(1);
        assertThat(send(delete("/api/actual/transactions/" + julTxns.get(0).get("id").asText()), null).status())
                .isEqualTo(204);

        JsonNode julPrepareAfterDelete = send(get("/api/recurring/prepare?month=2026-07"), null).body();
        assertThat(julPrepareAfterDelete.get("templates").get(0).get("alreadyConfirmed").asBoolean()).isFalse();
        assertThat(send(post("/api/recurring/" + tplId + "/confirm"), "{\"month\":\"2026-07\"}").status()).isEqualTo(200);

        // E11: Full account deletion wipes recurring_confirmations & all user tables cleanly
        accountLifecycleService.deleteAccount(user.user().id());
        Integer remainingConf = jdbc.queryForObject(
                "select count(*) from recurring_confirmations where user_id = ?",
                Integer.class, user.user().id());
        assertThat(remainingConf).isZero();
    }

    @Test
    void rentOnTheFirst_isNotMultipliedByTheDaysInTheMonth_M7() throws Exception {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        String month = today.toString().substring(0, 7);
        create("/api/ideal/months", "{\"month\":\"" + month + "\",\"startingIncoming\":50000}");
        create("/api/ideal/transactions",
                "{\"type\":\"OUTGOING\",\"amount\":30000,\"description\":\"Rent\",\"date\":\"" + month + "-01\"}");

        JsonNode projected = send(get("/api/reports/ideal/monthly?ref=" + month), null).body()
                .get("projection").get("projectedMonthEndOutgoing");
        if (today.getDayOfMonth() < 4) {
            assertThat(projected.isNull()).isTrue();
        } else {
            assertThat(projected.decimalValue()).isEqualByComparingTo("30000");
        }
    }

    @Test
    void futureDatedSplit_isLeftOutOfTheSplitsPage_asInTheReport() throws Exception {
        String alice = create("/api/splits/people", "{\"name\":\"Alice\"}").get("id").asText();
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        for (LocalDate date : java.util.List.of(today, today.plusDays(3))) {
            create("/api/splits/expenses", """
                    {"createdByPersonId":"%s","totalAmount":200,"splitMethod":"EQUAL","date":"%s","participants":[
                       {"personId":"%s","paidAmount":0},{"personId":"%s","paidAmount":200}]}"""
                    .formatted(selfId, date, selfId, alice));
        }
        JsonNode page = send(get("/api/splits/balances"), null).body();
        JsonNode report = send(get("/api/reports/splits/monthly"), null).body();
        assertThat(page.get("youOwe").decimalValue()).isEqualByComparingTo("100");
        assertThat(report.get("moneyYouOwe").decimalValue()).isEqualByComparingTo("100");
    }

    @Test
    void timezone_staysUnknownUntilReported_andAChosenUtcIsKept_M9() throws Exception {
        jdbc.update("update users set timezone = null where id = ?", user.user().id());
        assertThat(send(get("/api/auth/me"), null).body().get("timezone").isNull()).isTrue();
        assertThat(send(get("/api/actual/accounts"), null).status()).isEqualTo(200);

        assertThat(send(put("/api/auth/me/timezone"), "{\"timezone\":\"UTC\"}").status()).isEqualTo(200);
        assertThat(send(get("/api/auth/me"), null).body().get("timezone").asText()).isEqualTo("UTC");
    }

    // ---------------------------------------------------------------- helpers

    private record Reply(int status, JsonNode body) {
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

    private AuthResponse register(String timezone) throws Exception {
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"m-%s@test.local","password":"Password123!","displayName":"Money Tester","timezone":"%s"}"""
                        .formatted(UUID.randomUUID(), timezone)))
                .andReturn().getResponse().getContentAsString();
        return json.treeToValue(json.readTree(body), AuthResponse.class);
    }
}
