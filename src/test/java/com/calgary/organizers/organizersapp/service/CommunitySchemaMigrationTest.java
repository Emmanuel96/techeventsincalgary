package com.calgary.organizers.organizersapp.service;

import static org.assertj.core.api.Assertions.*;

import java.sql.DriverManager;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;

class CommunitySchemaMigrationTest {

    @Test
    void backfillsExistingEventsWithoutDeletingGroupsOrFollowerPreferences() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:migration;MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "")) {
            var sql = connection.createStatement();
            sql.execute(
                "create table jhi_group (id bigint primary key, name varchar(255), organizer_id varchar(255), event_source varchar(255))"
            );
            sql.execute("create table event (id bigint primary key, organizer_id varchar(255), event_source varchar(255))");
            sql.execute("create table user_excluded_groups (user_id bigint, group_id bigint)");
            sql.execute("insert into jhi_group values (1,'Old','old','MEET_UP'),(2,'Legacy duplicate','old','MEET_UP')");
            sql.execute("insert into event values (10,'old','MEET_UP')");
            sql.execute("insert into user_excluded_groups values (5,1),(6,2)");
            var database = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(connection));
            try (
                var liquibase = new Liquibase(
                    "config/liquibase/changelog/20261130000100_community_source_history.xml",
                    new ClassLoaderResourceAccessor(),
                    database
                )
            ) {
                liquibase.update(new liquibase.Contexts());
                var result = sql.executeQuery("select community_id, superseded from event where id=10");
                result.next();
                assertThat(result.getLong(1)).isEqualTo(1L);
                assertThat(result.getBoolean(2)).isFalse();
                result = sql.executeQuery("select count(*) from user_excluded_groups");
                result.next();
                assertThat(result.getInt(1)).isEqualTo(2);
                result = sql.executeQuery("select count(*) from jhi_group");
                result.next();
                assertThat(result.getInt(1)).isEqualTo(2);
            }
        }
    }
}
