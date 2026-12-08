package com.caredesk.caredesk.service;

import com.caredesk.caredesk.model.FaceEnrollment;
import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.FaceEnrollmentRepository;
import com.caredesk.caredesk.repository.UsersRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import com.caredesk.caredesk.exception.InvalidRequestException;

import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;

/** Coordinates CompreFace image enrollment and the persistent link to a CareDesk staff account. */
@Service
public class FaceEnrollmentService {

    private static final long MAX_IMAGE_SIZE = 5 * 1024 * 1024;

    private final UsersRepository usersRepository;
    private final FaceEnrollmentRepository enrollmentRepository;
    private final CompreFaceClient comprefaceClient;

    public FaceEnrollmentService(
            UsersRepository usersRepository,
            FaceEnrollmentRepository enrollmentRepository,
            CompreFaceClient comprefaceClient
    ) {
        this.usersRepository = usersRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.comprefaceClient = comprefaceClient;
    }

    /**
     * Enrolls a staff image in CompreFace and stores the resulting account-to-subject link.
     *
     * @param userId the authenticated staff account ID
     * @param image the uploaded image
     * @throws ResponseStatusException for invalid uploads, missing staff, or duplicate enrollment
     */
    @Transactional
    public void enroll(Long userId, MultipartFile image) {

        if (image == null || image.isEmpty()) {
            throw new InvalidRequestException("Please upload a face image.");
        }

        if (image.getSize() > MAX_IMAGE_SIZE) {
            throw new InvalidRequestException("The image must not exceed 5 MB.");
        }

        String contentType = image.getContentType();

        if (contentType == null || !contentType.toLowerCase(Locale.ROOT)
                .startsWith("image/")) {
            throw new InvalidRequestException("The uploaded file must be an image.");
        }

        Users user = usersRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Staff account not found."
                ));

        String role = user.getRole().getName()
                .trim()
                .toUpperCase(Locale.ROOT)
                .replaceFirst("^ROLE_", "");

        if (!role.equals("ADMIN")
                && !role.equals("DOCTOR")
                && !role.equals("RECEPTIONIST")) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Face enrollment is available only to staff."
            );
        }

        if (enrollmentRepository.existsByUser_Id(userId)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A face is already registered for this account."
            );
        }

        UUID subjectId = UUID.randomUUID();

        comprefaceClient.enroll(subjectId.toString(), image);

        FaceEnrollment enrollment = new FaceEnrollment();
        enrollment.setUser(user);
        enrollment.setComprefaceSubjectId(subjectId);
        enrollment.setEnrolledAt(OffsetDateTime.now());

        enrollmentRepository.save(enrollment);
    }
}
