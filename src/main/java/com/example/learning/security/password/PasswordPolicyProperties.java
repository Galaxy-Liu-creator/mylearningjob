package com.example.learning.security.password;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "app.security.password")
public class PasswordPolicyProperties {

    @Min(12)
    private int minLength = 12;

    @Min(64)
    @Max(1024)
    private int maxLength = 128;

    @Min(20)
    private double normalMinEntropy = 35.0;

    @Min(30)
    private double privilegedMinEntropy = 50.0;

    private boolean pwnedCheckEnabled = true;
    private boolean privilegedFailClosed = true;
    private Duration pwnedTimeout = Duration.ofSeconds(3);

    public int getMinLength() { return minLength; }
    public void setMinLength(int minLength) { this.minLength = minLength; }
    public int getMaxLength() { return maxLength; }
    public void setMaxLength(int maxLength) { this.maxLength = maxLength; }
    public double getNormalMinEntropy() { return normalMinEntropy; }
    public void setNormalMinEntropy(double normalMinEntropy) { this.normalMinEntropy = normalMinEntropy; }
    public double getPrivilegedMinEntropy() { return privilegedMinEntropy; }
    public void setPrivilegedMinEntropy(double privilegedMinEntropy) { this.privilegedMinEntropy = privilegedMinEntropy; }
    public boolean isPwnedCheckEnabled() { return pwnedCheckEnabled; }
    public void setPwnedCheckEnabled(boolean pwnedCheckEnabled) { this.pwnedCheckEnabled = pwnedCheckEnabled; }
    public boolean isPrivilegedFailClosed() { return privilegedFailClosed; }
    public void setPrivilegedFailClosed(boolean privilegedFailClosed) { this.privilegedFailClosed = privilegedFailClosed; }
    public Duration getPwnedTimeout() { return pwnedTimeout; }
    public void setPwnedTimeout(Duration pwnedTimeout) { this.pwnedTimeout = pwnedTimeout; }
}
