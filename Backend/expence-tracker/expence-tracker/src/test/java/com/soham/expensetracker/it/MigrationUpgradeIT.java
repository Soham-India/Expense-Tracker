package com.soham.expensetracker.it;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Upgrades a database that already holds V2 data, which is what production
 * does. The other suites only ever migrate an empty database.
 */
class MigrationUpgradeIT extends AbstractPostgresIT {

    @Autowired private JdbcTemplate admin;
    @Autowired private Environment env;

    private final String database = "upgrade_" + UUID.randomUUID().toString().replace("-", "");
    private JdbcTemplate db;
    private DriverManagerDataSource source;

    @BeforeEach
    void createV2Database() {
        admin.execute("create database " + database);
        String url = env.getProperty("spring.datasource.url").replaceFirst("(://[^/]+/)[^?]+", "$1" + database);
        source = new DriverManagerDataSource(url, env.getProperty("spring.datasource.username"),
                env.getProperty("spring.datasource.password"));
        db = new JdbcTemplate(source);
        flyway("2").migrate();
        db.execute("""
                insert into users (id, email, password_hash, display_name) values
                  ('00000000-0000-0000-0000-00000000000a', 'a@x', 'h', 'A'),
                  ('00000000-0000-0000-0000-00000000000b', 'b@x', 'h', 'B');
                insert into categories (id, user_id, name) values
                  ('10000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-00000000000a', 'Food'),
                  ('10000000-0000-0000-0000-00000000000b', '00000000-0000-0000-0000-00000000000b', 'Food');
                insert into subcategories (id, category_id, name) values
                  ('20000000-0000-0000-0000-00000000000a', '10000000-0000-0000-0000-00000000000a', 'Lunch');
                insert into accounts (id, user_id, name, account_type) values
                  ('30000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-00000000000a', 'Bank', 'BANK'),
                  ('30000000-0000-0000-0000-00000000000b', '00000000-0000-0000-0000-00000000000b', 'Bank', 'BANK');
                insert into actual_transactions (id, user_id, type, amount, category_id, subcategory_id, account_id, txn_date) values
                  ('40000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-00000000000a', 'OUTGOING', 12.34,
                   '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
                   '30000000-0000-0000-0000-00000000000a', '2026-01-02'),
                  ('40000000-0000-0000-0000-00000000000c', '00000000-0000-0000-0000-00000000000a', 'INCOMING', 1,
                   null, null, null, '2026-01-03');
                insert into people (id, user_id, name, is_self) values
                  ('50000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-00000000000a', 'Me', true),
                  ('50000000-0000-0000-0000-00000000000c', '00000000-0000-0000-0000-00000000000a', 'Ann', false);
                insert into split_expenses (id, user_id, created_by, total_amount, split_method, expense_date) values
                  ('60000000-0000-0000-0000-00000000000a', '00000000-0000-0000-0000-00000000000a',
                   '50000000-0000-0000-0000-00000000000a', 100, 'EQUAL', '2026-01-02');
                insert into split_participants (split_expense_id, person_id, share_amount, paid_amount) values
                  ('60000000-0000-0000-0000-00000000000a', '50000000-0000-0000-0000-00000000000a', 50, 100),
                  ('60000000-0000-0000-0000-00000000000a', '50000000-0000-0000-0000-00000000000c', 50, 0);
                insert into settlements (user_id, from_person_id, to_person_id, amount, settlement_date, actual_transaction_id) values
                  ('00000000-0000-0000-0000-00000000000a', '50000000-0000-0000-0000-00000000000c',
                   '50000000-0000-0000-0000-00000000000a', 20, '2026-01-04', '40000000-0000-0000-0000-00000000000a');
                """);
    }

    @AfterEach
    void dropDatabase() {
        admin.execute("drop database if exists " + database + " with (force)");
    }

    @Test
    void existingData_survivesUnchanged() {
        String snapshot = """
                select (select sum(amount) from actual_transactions) || '|' || (select count(*) from actual_transactions)
                    || '|' || (select sum(share_amount) || ',' || sum(paid_amount) from split_participants)
                    || '|' || (select sum(amount) from settlements where actual_transaction_id is not null)
                    || '|' || (select count(category_id) from actual_transactions)""";
        String before = db.queryForObject(snapshot, String.class);
        flyway(null).migrate();
        assertThat(db.queryForObject(snapshot, String.class)).isEqualTo(before);
        assertThat(db.queryForObject("select count(*) from split_participants where user_id = "
                + "'00000000-0000-0000-0000-00000000000a'", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("select sum(version) from actual_transactions", Integer.class)).isZero();
        // V7: accounts from before time zones existed are "unknown", so the app can fill them in
        assertThat(db.queryForObject("select count(timezone) from users", Integer.class)).isZero();
    }

    @Test
    void crossUserData_stopsTheUpgrade_andChangesNothing() {
        db.update("update actual_transactions set account_id = '30000000-0000-0000-0000-00000000000b' "
                + "where id = '40000000-0000-0000-0000-00000000000a'");
        assertThatThrownBy(() -> flyway(null).migrate()).isInstanceOf(FlywayException.class)
                .hasMessageContaining("Invalid account/category ownership");
        assertThat(db.queryForList("select version from flyway_schema_history", String.class)).containsExactly("1", "2");
        assertThat(db.queryForObject("select count(*) from information_schema.columns where table_name = "
                + "'split_participants' and column_name = 'user_id'", Integer.class)).isZero();
    }

    @Test
    void noIndex_repeatsTheLeadingColumnsOfAnother() {
        flyway(null).migrate();
        List<String> redundant = db.queryForList("""
                select a.indexrelid::regclass || ' is covered by ' || b.indexrelid::regclass
                from pg_index a join pg_index b on a.indrelid = b.indrelid and a.indexrelid <> b.indexrelid
                where a.indrelid::regclass::text not like 'flyway%'
                  and not a.indisunique and a.indpred is null and b.indpred is null
                  and (b.indkey::text || ' ') like (a.indkey::text || ' %')
                """, String.class);
        assertThat(redundant).isEmpty();
    }

    private Flyway flyway(String target) {
        var config = Flyway.configure().dataSource(source).locations("classpath:db/migration");
        return (target == null ? config : config.target(target)).load();
    }
}
