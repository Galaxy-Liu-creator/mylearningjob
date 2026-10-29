package com.example.learning.document.upload;

import org.springframework.context.annotation.*;
import org.springframework.scheduling.concurrent.*;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class ImportUploadConfiguration {
    @Bean("importUploadExecutor") public ThreadPoolTaskExecutor executor() {
        ThreadPoolTaskExecutor executor=new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);executor.setMaxPoolSize(2);executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("import-upload-");executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);executor.setAwaitTerminationSeconds(30);return executor;
    }
    // Keep existing unqualified jobs on the default scheduler, away from upload lease heartbeats.
    @Bean("taskScheduler") public ThreadPoolTaskScheduler defaultScheduler() {
        ThreadPoolTaskScheduler scheduler=new ThreadPoolTaskScheduler();scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("scheduled-task-");return scheduler;
    }
    @Bean("importUploadScheduler") public ThreadPoolTaskScheduler scheduler() {
        ThreadPoolTaskScheduler scheduler=new ThreadPoolTaskScheduler();scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("import-upload-dispatch-");return scheduler;
    }
}
