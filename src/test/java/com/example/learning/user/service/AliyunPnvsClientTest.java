package com.example.learning.user.service;

import com.aliyun.dypnsapi20170525.Client;
import com.aliyun.dypnsapi20170525.models.*;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AliyunPnvsClientTest {
    private final PnvsProperties properties = new PnvsProperties(true, "synthetic-id", "synthetic-secret",
            "测试签名", "100001", "learning-register", 5, 10, 20, 100);
    private final Client sdk = mock(Client.class);
    private final AliyunPnvsClient provider = new AliyunPnvsClient(properties, sdk);
    private final String id = java.util.UUID.randomUUID().toString();

    @Test
    void sendsManagedSixDigitCodesWithoutReturningTheCode() throws Exception {
        var body = new SendSmsVerifyCodeResponseBody().setSuccess(true).setCode("OK")
                .setModel(new SendSmsVerifyCodeResponseBody.SendSmsVerifyCodeResponseBodyModel().setOutId(id));
        when(sdk.sendSmsVerifyCodeWithOptions(any(), any())).thenReturn(new SendSmsVerifyCodeResponse().setBody(body));
        provider.send("13800000000", id);
        var request = ArgumentCaptor.forClass(SendSmsVerifyCodeRequest.class);
        verify(sdk).sendSmsVerifyCodeWithOptions(request.capture(), any());
        assertEquals(6L, request.getValue().getCodeLength());
        assertEquals(300L, request.getValue().getValidTime());
        assertEquals(60L, request.getValue().getInterval());
        assertEquals(1L, request.getValue().getDuplicatePolicy());
        assertFalse(request.getValue().getReturnVerifyCode());
        assertTrue(request.getValue().getTemplateParam().contains("##code##"));
        assertEquals("learning-register", request.getValue().getSchemeName());
    }

    @Test
    void apiSuccessWithUnknownVerificationMustNotAuthenticate() throws Exception {
        var model = new CheckSmsVerifyCodeResponseBody.CheckSmsVerifyCodeResponseBodyModel().setOutId(id).setVerifyResult("UNKNOWN");
        var body = new CheckSmsVerifyCodeResponseBody().setSuccess(true).setCode("OK").setModel(model);
        when(sdk.checkSmsVerifyCodeWithOptions(any(), any())).thenReturn(new CheckSmsVerifyCodeResponse().setBody(body));
        assertFalse(provider.verify("13800000000", id, "123456"));
        model.setVerifyResult("PASS");
        assertTrue(provider.verify("13800000000", id, "123456"));
        model.setOutId("another-challenge");
        assertEquals(ErrorCode.SMS_UNAVAILABLE, assertThrows(BusinessException.class,
                () -> provider.verify("13800000000", id, "123456")).getErrorCode());
    }

    @Test
    void disabledAndFailedProvidersFailExplicitlyWithoutLeakingCredentials() throws Exception {
        var disabled = new AliyunPnvsClient(new PnvsProperties(false, "", "", "", "100001", "learning-register", 5, 10, 20, 100), sdk);
        assertEquals(ErrorCode.SMS_UNAVAILABLE, assertThrows(BusinessException.class,
                () -> disabled.send("13800000000", id)).getErrorCode());
        when(sdk.sendSmsVerifyCodeWithOptions(any(), any())).thenThrow(new RuntimeException("sensitive-provider-detail"));
        var error = assertThrows(BusinessException.class, () -> provider.send("13800000000", id));
        assertEquals(ErrorCode.SMS_UNAVAILABLE, error.getErrorCode());
        assertFalse(error.getMessage().contains("sensitive-provider-detail"));
        assertFalse(properties.toString().contains("synthetic-secret"));
        assertThrows(IllegalArgumentException.class, () -> new PnvsProperties(true, "", "", "", "", "", 5, 10, 20, 100));
    }
}
