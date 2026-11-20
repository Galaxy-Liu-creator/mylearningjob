package com.example.learning.user.service;

import com.aliyun.dypnsapi20170525.Client;
import com.aliyun.dypnsapi20170525.models.CheckSmsVerifyCodeRequest;
import com.aliyun.dypnsapi20170525.models.SendSmsVerifyCodeRequest;
import com.aliyun.teaopenapi.models.Config;
import com.aliyun.teautil.models.RuntimeOptions;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Only the server talks to PNVS. The SDK handles request signing and TLS verification. */
@Component
@Slf4j
public class AliyunPnvsClient {
    private final PnvsProperties properties;
    private final Client client;

    @Autowired
    public AliyunPnvsClient(PnvsProperties properties) throws Exception {
        this(properties, properties.enabled() ? new Client(new Config()
                .setAccessKeyId(properties.accessKeyId()).setAccessKeySecret(properties.accessKeySecret())
                .setEndpoint("dypnsapi.aliyuncs.com").setProtocol("HTTPS")) : null);
    }

    AliyunPnvsClient(PnvsProperties properties, Client client) {
        this.properties = properties;
        this.client = client;
    }

    public void requireEnabled() {
        if (!properties.enabled()) throw new BusinessException(ErrorCode.SMS_UNAVAILABLE,
                "短信注册尚未配置，请使用邮箱注册");
    }

    public void send(String phone, String verificationId) {
        requireEnabled();
        try {
            var response = client.sendSmsVerifyCodeWithOptions(new SendSmsVerifyCodeRequest()
                    .setPhoneNumber(phone).setCountryCode("86").setSchemeName(properties.schemeName())
                    .setSignName(properties.signName()).setTemplateCode(properties.templateCode())
                    .setTemplateParam("{\"code\":\"##code##\",\"min\":\"5\"}")
                    .setCodeLength(6L).setCodeType(1L).setValidTime(300L).setInterval(60L)
                    .setDuplicatePolicy(1L).setReturnVerifyCode(false).setOutId(verificationId), runtime());
            if (response == null || response.getBody() == null) throw unavailable();
            var body = response.getBody();
            assertSuccess(body.getSuccess(), body.getCode());
            if (body.getModel() == null || !verificationId.equals(body.getModel().getOutId())) throw unavailable();
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            log.warn("PNVS send failed errorType={}", exception.getClass().getSimpleName());
            throw unavailable();
        }
    }

    public boolean verify(String phone, String verificationId, String code) {
        requireEnabled();
        try {
            var response = client.checkSmsVerifyCodeWithOptions(new CheckSmsVerifyCodeRequest()
                    .setPhoneNumber(phone).setCountryCode("86").setSchemeName(properties.schemeName())
                    .setOutId(verificationId).setVerifyCode(code).setCaseAuthPolicy(1L), runtime());
            if (response == null || response.getBody() == null) throw unavailable();
            var body = response.getBody();
            assertSuccess(body.getSuccess(), body.getCode());
            if (body.getModel() == null || !verificationId.equals(body.getModel().getOutId())) throw unavailable();
            String result = body.getModel().getVerifyResult();
            if ("PASS".equals(result)) return true;
            if ("UNKNOWN".equals(result)) return false;
            throw unavailable();
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            log.warn("PNVS verify failed errorType={}", exception.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static RuntimeOptions runtime() {
        // Do not retry a billed send after an ambiguous network timeout.
        return new RuntimeOptions().setConnectTimeout(5000).setReadTimeout(5000).setAutoretry(false);
    }

    private static void assertSuccess(Boolean success, String code) {
        if (Boolean.TRUE.equals(success) && "OK".equals(code)) return;
        if ("BUSINESS_LIMIT_CONTROL".equals(code) || "FREQUENCY_FAIL".equals(code)) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
        throw unavailable();
    }

    private static BusinessException unavailable() {
        return new BusinessException(ErrorCode.SMS_UNAVAILABLE, "短信认证服务暂时不可用，请稍后重试");
    }
}
