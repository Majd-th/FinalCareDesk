
package com.caredesk.caredesk.notification;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AppointmentReminderScheduler {

    private final AppointmentReminderService reminderService;

    public AppointmentReminderScheduler(
            AppointmentReminderService reminderService) {
        this.reminderService = reminderService;
    }

    /**
     * Triggers reminder processing every 15 minutes.
     */
    @Scheduled(fixedRate = 900000)
    public void scheduleUpcomingReminders() {
        reminderService.processUpcomingReminders();
    }
}

