package com.krikbuzz.live.config;

import com.krikbuzz.live.entity.UserEntity;
import com.krikbuzz.live.repository.MatchRepository;
import com.krikbuzz.live.repository.UserRepository;
import com.krikbuzz.live.service.MatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Idempotently initializes the persistent `demo` match and optional env-configured accounts.
 * Preserves existing match scores, balls, and users across restarts.
 */
@Component
public class DataInitializer {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final MatchService matchService;
    private final MatchRepository matchRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    private final String demoMatchId;
    private final boolean simulatorEnabled;
    private final boolean autoResumeOnStartup;
    private final String adminEmail;
    private final String adminName;
    private final String adminPassword;
    private final String demoFanEmail;
    private final String demoFanName;
    private final String demoFanPassword;

    public DataInitializer(
            MatchService matchService,
            MatchRepository matchRepository,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${krikbuzz.simulator.demo-match-id:demo}") String demoMatchId,
            @Value("${krikbuzz.simulator.enabled:true}") boolean simulatorEnabled,
            @Value("${krikbuzz.simulator.auto-resume-on-startup:true}") boolean autoResumeOnStartup,
            @Value("${krikbuzz.seed.admin-email:}") String adminEmail,
            @Value("${krikbuzz.seed.admin-name:Krikbuzz Admin}") String adminName,
            @Value("${krikbuzz.seed.admin-password:}") String adminPassword,
            @Value("${krikbuzz.seed.demo-fan-email:}") String demoFanEmail,
            @Value("${krikbuzz.seed.demo-fan-name:Demo Fan}") String demoFanName,
            @Value("${krikbuzz.seed.demo-fan-password:}") String demoFanPassword) {
        this.matchService = matchService;
        this.matchRepository = matchRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.demoMatchId = demoMatchId;
        this.simulatorEnabled = simulatorEnabled;
        this.autoResumeOnStartup = autoResumeOnStartup;
        this.adminEmail = adminEmail;
        this.adminName = adminName;
        this.adminPassword = adminPassword;
        this.demoFanEmail = demoFanEmail;
        this.demoFanName = demoFanName;
        this.demoFanPassword = demoFanPassword;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() {
        var match = matchService.ensureDemoMatchExists(demoMatchId);
        if (simulatorEnabled && autoResumeOnStartup && "PAUSED".equalsIgnoreCase(match.getStatus())) {
            match.setStatus("LIVE");
            match = matchRepository.save(match);
            log.info("Auto-resumed demo match '{}' from PAUSED to LIVE on startup (cycle={}, innings={}, lastSeq={} preserved)",
                    match.getId(), match.getCycleNumber(), match.getCurrentInnings(), match.getLastSeq());
        }
        log.info("Match '{}' ready (cycle={}, innings={}, status={}, lastSeq={})",
                match.getId(), match.getCycleNumber(), match.getCurrentInnings(),
                match.getStatus(), match.getLastSeq());

        syncAdminFromEnv(adminEmail, adminName, adminPassword);
        seedUserIfConfigured(demoFanEmail, demoFanName, demoFanPassword, "fan");
        if (adminEmail == null || adminEmail.isBlank() || adminPassword == null || adminPassword.isBlank()) {
            log.info("No ADMIN_EMAIL/ADMIN_PASSWORD env vars configured; skipping initial admin seed.");
        }
    }

    /**
     * Securely creates or updates the admin account from environment variables without
     * creating duplicates or logging passwords.
     */
    public void syncAdminFromEnv(String email, String name, String rawPassword) {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            return;
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        String resolvedName = (name == null || name.isBlank()) ? "Admin" : name.trim();

        var byEmail = userRepository.findByEmailIgnoreCase(normalized);
        if (byEmail.isPresent()) {
            UserEntity existing = byEmail.get();
            boolean changed = false;
            if (!"admin".equalsIgnoreCase(existing.getRole())) {
                existing.setRole("admin");
                changed = true;
            }
            if (!resolvedName.equals(existing.getName())) {
                existing.setName(resolvedName);
                changed = true;
            }
            if (!passwordEncoder.matches(rawPassword, existing.getPasswordHash())) {
                existing.setPasswordHash(passwordEncoder.encode(rawPassword));
                changed = true;
            }
            if (changed) {
                userRepository.save(existing);
                log.info("Updated existing admin account from environment configuration: {}", normalized);
            } else {
                log.info("Admin account already up to date: {}", normalized);
            }
            return;
        }

        var existingAdmins = userRepository.findByRoleIgnoreCase("admin");
        if (existingAdmins.size() == 1) {
            UserEntity singleAdmin = existingAdmins.get(0);
            singleAdmin.setEmail(normalized);
            singleAdmin.setName(resolvedName);
            singleAdmin.setRole("admin");
            singleAdmin.setPasswordHash(passwordEncoder.encode(rawPassword));
            userRepository.save(singleAdmin);
            log.info("Updated existing admin account email/credentials from environment configuration: {}", normalized);
            return;
        }

        if (existingAdmins.isEmpty()) {
            UserEntity user = new UserEntity();
            user.setEmail(normalized);
            user.setName(resolvedName);
            user.setPasswordHash(passwordEncoder.encode(rawPassword));
            user.setRole("admin");
            userRepository.save(user);
            log.info("Seeded admin account from environment configuration: {}", normalized);
        } else {
            log.warn("Multiple admin accounts exist ({}); skipping automatic email replacement for {}",
                    existingAdmins.size(), normalized);
        }
    }

    private void seedUserIfConfigured(String email, String name, String rawPassword, String role) {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            return;
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalized)) {
            return;
        }
        UserEntity user = new UserEntity();
        user.setEmail(normalized);
        user.setName((name == null || name.isBlank()) ? role.toUpperCase(Locale.ROOT) : name.trim());
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        userRepository.save(user);
        log.info("Seeded {} account from environment configuration: {}", role, normalized);
    }
}
