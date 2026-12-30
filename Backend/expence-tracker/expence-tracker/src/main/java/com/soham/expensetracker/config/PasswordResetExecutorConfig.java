package com.soham.expensetracker.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Slf4j
@Configuration
public class PasswordResetExecutorConfig {

    public static final String EXECUTOR = "passwordResetExecutor";

    // defaultCandidate = false keeps Boot's own applicationTaskExecutor in place.
    @Bean(name = EXECUTOR, defaultCandidate = false)
    public ThreadPoolTaskExecutor passwordResetExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("password-reset-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(100);
        executor.setAllowCoreThreadTimeOut(true);
        executor.setRejectedExecutionHandler((task, pool) ->
                log.warn("Password reset queue is full or shutting down, request dropped"));
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        return executor;
    }
}
