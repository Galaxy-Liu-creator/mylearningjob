package com.example.learning.document.upload;

import com.example.learning.support.TestBackend;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ImportUploadMigrationIntegrationTest {
    @Test void upgradeBackfillsOldFailedTaskWithoutQueuingItOrChangingLegacyData() {
        String url=TestBackend.migrationJdbcUrl();String username=TestBackend.migrationUsername(),password=TestBackend.migrationPassword();
        var old=Flyway.configure().dataSource(url,username,password).cleanDisabled(false).target("14.6").load();old.clean();old.migrate();
        var jdbc=new JdbcTemplate(new DriverManagerDataSource(url,username,password));String name="migration-"+UUID.randomUUID();
        jdbc.update("INSERT INTO user(username,password,role,status,created_at,updated_at) VALUES(?,?,'ROLE_USER',1,NOW(),NOW())",name,UUID.randomUUID().toString());
        Long owner=jdbc.queryForObject("SELECT id FROM user WHERE username=?",Long.class,name);
        jdbc.update("INSERT INTO document_import_task(owner_user_id,file_name,import_type,status,error_message,created_at,updated_at) VALUES(?,'legacy.pdf','QUESTION_BANK','FAILED','原有失败原因',NOW(),NOW())",owner);
        Long task=jdbc.queryForObject("SELECT id FROM document_import_task WHERE owner_user_id=?",Long.class,owner);
        Flyway.configure().dataSource(url,username,password).load().migrate();
        assertEquals("LEGACY",jdbc.queryForObject("SELECT status FROM import_upload WHERE task_id=?",String.class,task));
        assertEquals("原有失败原因",jdbc.queryForObject("SELECT error_message FROM import_upload WHERE task_id=?",String.class,task));
        assertEquals("FAILED",jdbc.queryForObject("SELECT status FROM document_import_task WHERE id=?",String.class,task));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM import_upload WHERE status='QUEUED'",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE version='15'",Integer.class));
    }
}
