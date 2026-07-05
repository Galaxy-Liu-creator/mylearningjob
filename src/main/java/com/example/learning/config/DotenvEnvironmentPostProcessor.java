package com.example.learning.config;

import me.paulschwarz.springdotenv.DotenvPropertySource;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * 把 .env 属性源注入 Environment（经 META-INF/spring.factories 注册）。
 *
 * 为什么不用 spring-dotenv 自带的 DotenvApplicationRunListener：
 * Spring Boot 4 把 ConfigurableBootstrapContext 移到了 org.springframework.boot.bootstrap 包，
 * spring-dotenv 4.0.0 编译的 environmentPrepared(旧包名, ...) 不再构成覆写，
 * 监听器静默失效（bootRun 下 .env 完全不生效，测试因显式挂 DotenvApplicationInitializer 而幸免）。
 * 本类走 Boot 4 的 EnvironmentPostProcessor 扩展点，属性源仍插在系统环境变量之后
 * （真实环境变量优先，CI 覆盖 / 本地 .env 兜底的语义不变）。
 */
public class DotenvEnvironmentPostProcessor implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        DotenvPropertySource.addToEnvironment(environment);
    }
}
