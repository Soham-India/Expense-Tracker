package com.soham.expensetracker.controller;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthControllerTest {

    @Test
    void live_neverTouchesDatabase_andReturnsUp() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HealthController(dataSource)).build();

        mockMvc.perform(get("/api/health/live"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.probe").value("liveness"));

        verifyNoInteractions(dataSource);
    }

    @Test
    void plainHealth_neverTouchesDatabase_soRenderPollingLetsItSleep() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        MockMvcBuilders.standaloneSetup(new HealthController(dataSource)).build()
                .perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        verifyNoInteractions(dataSource);
    }

    @Test
    void ready_followsTheDatabase_andRecovers() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(connection.isValid(anyInt())).thenReturn(true);
        when(dataSource.getConnection())
                .thenThrow(new SQLException("connection refused"))
                .thenReturn(connection);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HealthController(dataSource)).build();

        mockMvc.perform(get("/api/health/ready"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.database").value("DOWN"));
        mockMvc.perform(get("/api/health/ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.database").value("UP"));
    }

    @Test
    void ready_answersQuickly_andUsesOneConnection_whenTheDatabaseHangs() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenAnswer(call -> {
            Thread.sleep(30_000);
            return null;
        });
        var controller = new HealthController(dataSource, Duration.ofMillis(200));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            for (int i = 0; i < 3; i++) {
                mockMvc.perform(get("/api/health/ready")).andExpect(status().isServiceUnavailable());
            }
        });
        verify(dataSource, times(1)).getConnection();
        controller.stop();
    }
}
