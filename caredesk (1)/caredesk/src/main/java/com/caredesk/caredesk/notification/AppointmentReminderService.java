
package com.caredesk.caredesk.notification;
import org.springframework.scheduling.annotation.Scheduled;
import com.caredesk.caredesk.model.Appointments;
import com.caredesk.caredesk.repository.AppointmentsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

@Service
public class AppointmentReminderService {

    private static final Logger log =
            LoggerFactory.getLogger(AppointmentReminderService.class);

    private final AppointmentsRepository appointmentsRepository;

    public AppointmentReminderService(
            AppointmentsRepository appointmentsRepository) {
        this.appointmentsRepository = appointmentsRepository;
    }

    @Async("appointmentTaskExecutor")
    public void processUpcomingReminders() {

        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime next24Hours = now.plusHours(24);

        List<Appointments> appointments =
                appointmentsRepository.findUpcomingAppointments(
                        now, next24Hours
                );

        for (Appointments appointment : appointments) {
            log.info(
                    "Upcoming appointment reminder processed. Appointment ID: {}",
                    appointment.getId()
            );
        }

        log.info(
                "Reminder processing completed. Found {} upcoming appointments.",
                appointments.size()
        );
    }
}

