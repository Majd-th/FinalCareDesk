package com.caredesk.caredesk.notification;

import com.caredesk.caredesk.config.AsyncConfig;
import com.caredesk.caredesk.repository.AppointmentsRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(AppointmentReminderServiceTest.TestConfig.class)
class AppointmentReminderServiceTest {

    @Autowired
    private AppointmentReminderService reminderService;

    @Autowired
    private AppointmentsRepository repository;

    @Test
    void shouldProcessRemindersOnBackgroundThread() throws Exception {

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> threadName = new AtomicReference<>();

        when(repository.findUpcomingAppointments(
                any(OffsetDateTime.class),
                any(OffsetDateTime.class)
        )).thenAnswer(invocation -> {
            threadName.set(Thread.currentThread().getName());
            latch.countDown();
            return List.of();
        });

        reminderService.processUpcomingReminders();

        assertTrue(
                latch.await(5, TimeUnit.SECONDS),
                "Background reminder processing did not execute"
        );

        assertNotNull(threadName.get());
        assertTrue(
                threadName.get().startsWith("appointment-worker-"),
                "Reminder should run on the dedicated background executor"
        );

        verify(repository).findUpcomingAppointments(
                any(OffsetDateTime.class),
                any(OffsetDateTime.class)
        );
    }

    @TestConfiguration
    @Import({
            AsyncConfig.class,
            AppointmentReminderService.class
    })
    static class TestConfig {

        @Bean
        AppointmentsRepository appointmentsRepository() {
            return mock(AppointmentsRepository.class);
        }
    }
}

