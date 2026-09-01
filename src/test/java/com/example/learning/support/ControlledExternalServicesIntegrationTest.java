package com.example.learning.support;

import com.example.learning.ai.client.AiClient;
import com.example.learning.file.service.MalwareScanner;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.service.sender.CodeSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** W0-B：受控替身必须在真实 Spring 装配中覆盖外部服务入口。 */
@SpringBootTest(properties = {
        "app.jwt.secret=controlled-external-services-test-key-at-least-32-bytes",
        "app.security.password.pwned-check-enabled=false",
        "app.mail.enabled=false"
})
@Import(ControlledExternalServicesTestConfiguration.class)
class ControlledExternalServicesIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired
    private AiClient aiClient;

    @Autowired
    private CodeSender codeSender;

    @Autowired
    private MalwareScanner malwareScanner;

    @Autowired
    private ControlledExternalServicesTestConfiguration.ControllableAiClient controllableAiClient;

    @Autowired
    private ControlledExternalServicesTestConfiguration.RecordingCodeSender recordingCodeSender;

    @Autowired
    private ControlledExternalServicesTestConfiguration.ControllableMalwareScanner controllableMalwareScanner;

    @AfterEach
    void resetDoubles() {
        controllableAiClient.reset();
        recordingCodeSender.clear();
        controllableMalwareScanner.reset();
    }

    @Test
    void injectsDeterministicDoublesWithoutCallingExternalInfrastructure() {
        controllableAiClient.respondWith(call -> "deterministic response for " + call.userContent());

        assertSame(controllableAiClient, aiClient);
        assertSame(recordingCodeSender, codeSender);
        assertSame(controllableMalwareScanner, malwareScanner);
        assertEquals("deterministic response for prompt", aiClient.chatCompletion("system", "prompt", false));

        codeSender.send(BindingChannel.EMAIL, "student@example.test", "123456");
        assertEquals(1, recordingCodeSender.sentCodes().size());
        assertEquals(BindingChannel.EMAIL, recordingCodeSender.sentCodes().getFirst().channel());

        assertEquals(MalwareScanner.Result.CLEAN, malwareScanner.scan(Path.of("not-read-by-test-double")));
        controllableMalwareScanner.returnResult(MalwareScanner.Result.INFECTED);
        assertEquals(MalwareScanner.Result.INFECTED, malwareScanner.scan(Path.of("second-path")));
    }
}
