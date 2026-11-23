package com.example.learning.subject.service;

import com.example.learning.support.TestBackend;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

class SubjectApplicationMigrationIntegrationTest {
    @Test void upgradePreservesAmbiguousLegacySubjectsAndCategoriesAndReservesOnlyUnambiguousNames() {
        String url = TestBackend.migrationJdbcUrl(), username = TestBackend.migrationUsername(), password = TestBackend.migrationPassword();
        var previous = Flyway.configure().dataSource(url, username, password).cleanDisabled(false).target("14.12").load();
        previous.clean(); previous.migrate();
        var jdbc = new JdbcTemplate(new DriverManagerDataSource(url, username, password));
        jdbc.update("INSERT INTO subject(name,sort,status,created_at) VALUES ('Migration unique',0,1,NOW()),('Duplicate',0,1,NOW()),('duplicate',1,1,NOW())");
        jdbc.update("INSERT INTO category(name,sort) VALUES ('Duplicate',0),('Duplicate',1)");
        Flyway.configure().dataSource(url, username, password).load().migrate();
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM subject", Integer.class));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM category WHERE subject_id IS NULL", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM subject_name_claim WHERE normalized_name='migration unique'", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM subject_name_claim WHERE normalized_name='duplicate'", Integer.class));
        Long subject = jdbc.queryForObject("SELECT id FROM subject WHERE name='Migration unique'", Long.class);
        jdbc.update("INSERT INTO category(name,sort,subject_id) VALUES ('New root',0,?)", subject);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO category(name,sort,subject_id) VALUES ('Second root',0,?)", subject));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("INSERT INTO category(name,sort,subject_id) VALUES ('Orphan',0,9223372036854775807)"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE version='15'", Integer.class));
    }
}
