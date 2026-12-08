
package com.caredesk.caredesk.service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.caredesk.caredesk.dto.AuthDto;
import com.caredesk.caredesk.dto.UserDto;
import com.caredesk.caredesk.mapper.UsersMapper;
import com.caredesk.caredesk.model.Users;
import com.caredesk.caredesk.repository.UsersRepository;
import com.caredesk.caredesk.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.caredesk.caredesk.exception.InvalidRequestException;
import com.caredesk.caredesk.model.FaceEnrollment;
import com.caredesk.caredesk.repository.FaceEnrollmentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.UUID;

/** Authenticates staff and issues the same JWT response for password and face login. */
@Service
public class AuthService {
    private static final Logger log =
            LoggerFactory.getLogger(AuthService.class);
    private final UsersRepository userRepository;
    private final UsersService usersService;
    private final UsersMapper mapper;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final String dummyHash;
    private final FaceEnrollmentRepository faceEnrollmentRepository;
    private final CompreFaceClient comprefaceClient;
    private final double minimumFaceSimilarity;

    private static final long MAX_FACE_IMAGE_SIZE = 5 * 1024 * 1024;
    public AuthService(
            UsersRepository userRepository,
            UsersService usersService,
            UsersMapper mapper,
            PasswordEncoder passwords,
            JwtService jwt,
            FaceEnrollmentRepository faceEnrollmentRepository,
            CompreFaceClient comprefaceClient,
            @Value("${app.face-recognition.min-similarity:0.85}")
            double minimumFaceSimilarity
    ) {
        this.userRepository = userRepository;
        this.usersService = usersService;
        this.mapper = mapper;
        this.passwords = passwords;
        this.jwt = jwt;
        this.dummyHash = passwords.encode("unusable-dummy-password");

        this.faceEnrollmentRepository = faceEnrollmentRepository;
        this.comprefaceClient = comprefaceClient;
        this.minimumFaceSimilarity = minimumFaceSimilarity;
    }

    /**
     * Verifies an active user's BCrypt password and returns the normal signed session.
     *
     * @param request the password login credentials
     * @return the staff identity and JWT
     */
    public AuthDto.AuthResponse login(AuthDto.LoginRequest request) {
        Users user = userRepository.findByEmail(request.getEmail()).orElse(null);
        String hash = user == null || !user.isActive() ? null : user.getPasswordHash();

        // Legacy plaintext credentials must be reset by an administrator.
        boolean bcrypt = hash != null
                && hash.matches("\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}");

        boolean matches;
        try {
            matches = passwords.matches(
                    request.getPassword(),
                    bcrypt ? hash : dummyHash
            );
        } catch (IllegalArgumentException ex) {
            matches = false;
        }

        if (!bcrypt || !matches) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid email or password."
            );
        }

        return mapper.toAuthResponse(
                user,
                jwt.generateToken(user.getId())
        );
    }


    /**
     * Resolves a recognized CompreFace subject to an active staff account.
     *
     * @param image the image submitted for recognition
     * @return the same identity and JWT response used for password login
     */
    public AuthDto.AuthResponse loginWithFace(MultipartFile image) {

        if (image == null || image.isEmpty()) {
            throw new InvalidRequestException("Please upload a face image.");
        }

        if (image.getSize() > MAX_FACE_IMAGE_SIZE) {
            throw new InvalidRequestException("The image must not exceed 5 MB.");
        }

        String contentType = image.getContentType();

        if (contentType == null
                || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new InvalidRequestException("The uploaded file must be an image.");
        }

        CompreFaceClient.RecognitionResult result =
                comprefaceClient.recognize(image);
        log.info(
                "Face recognition result: detectedFaces={}, subjectPresent={}, similarity={}, requiredSimilarity={}",
                result.detectedFaces(),
                result.subject() != null,
                result.similarity(),
                minimumFaceSimilarity
        );

        log.info("CompreFace returned subject ID: {}", result.subject());
        if (result.detectedFaces() != 1
                || result.subject() == null
                || result.similarity() < minimumFaceSimilarity) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Face could not be verified. Please use email and password."
            );
        }

        UUID subjectId;

        try {
            subjectId = UUID.fromString(result.subject());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Face could not be verified. Please use email and password."
            );
        }

        FaceEnrollment enrollment = faceEnrollmentRepository
                .findByComprefaceSubjectId(subjectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Face could not be verified. Please use email and password."
                ));
        log.info("Face subject matched an enrolled account.");
        Users user = userRepository.findById(enrollment.getUser().getId())
                .filter(Users::isActive)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Face could not be verified. Please use email and password."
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
                    "Face login is available only to staff accounts."
            );
        }

        return mapper.toAuthResponse(
                user,
                jwt.generateToken(user.getId())
        );
    }

    /** Creates a staff account using the authenticated actor and requested role, then returns the registration response. */
    public AuthDto.AuthResponse register(
            Long actorId,
            AuthDto.RegisterRequest request,
            Integer roleId
    ) {
        UserDto.Response created = usersService.create(actorId, UserDto.Request.builder()
                .email(request.getEmail()).fullName(request.getFullName())
                .password(request.getPassword()).roleId(roleId).build());
        Users savedUser = usersService.findEntity(created.getUserId());

        return mapper.toAuthResponse(
                savedUser,
                jwt.generateToken(savedUser.getId())
        );
    }
}
