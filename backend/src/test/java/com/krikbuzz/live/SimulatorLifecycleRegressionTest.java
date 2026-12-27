package com.krikbuzz.live;

import com.krikbuzz.live.config.DataInitializer;
import com.krikbuzz.live.cricket.RosterProvider;
import com.krikbuzz.live.dto.AdminDtos.SimulatorStatusDto;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import com.krikbuzz.live.repository.InningsRepository;
import com.krikbuzz.live.repository.MatchRepository;
import com.krikbuzz.live.service.AdminService;
import com.krikbuzz.live.service.MatchService;
import com.krikbuzz.live.service.MatchSimulatorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests ensuring the `demo` match never stays silently stuck PAUSED
 * across restarts or after Admin "Resume Auto-Sim".
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:krikbuzz_sim_lifecycle;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "krikbuzz.simulator.enabled=true",
        "krikbuzz.simulator.auto-resume-on-startup=true",
        "krikbuzz.simulator.interval-ms=600000"
})
class SimulatorLifecycleRegressionTest {

    @Autowired
    private MatchRepository matchRepository;

    @Autowired
    private InningsRepository inningsRepository;

    @Autowired
    private MatchService matchService;

    @Autowired
    private MatchSimulatorService simulatorService;

    @Autowired
    private AdminService adminService;

    @Autowired
    private DataInitializer dataInitializer;

    @Test
    void pausedDemoMatchAutoResumesOnStartupPreservingAllState() {
        MatchEntity match = matchService.ensureDemoMatchExists("demo");
        match.setCycleNumber(21);
        match.setCurrentInnings(1);
        match.setLastSeq(4742L);
        match.setStatus("PAUSED");
        matchRepository.save(match);

        InningsEntity inn = inningsRepository
                .findByMatchIdAndCycleNumberAndInningsNumber("demo", 21, 1)
                .orElseGet(() -> matchService.createInitialInnings(
                        "demo", 21, 1, RosterProvider.TEAM_A, RosterProvider.TEAM_B));
        inn.setRuns(118);
        inn.setWickets(4);
        inn.setLegalBalls(74); // 12.2 overs
        inningsRepository.save(inn);

        // Simulate backend restart initialization
        dataInitializer.initialize();

        MatchEntity after = matchRepository.findById("demo").orElseThrow();
        InningsEntity innAfter = inningsRepository
                .findByMatchIdAndCycleNumberAndInningsNumber("demo", 21, 1)
                .orElseThrow();
        assertEquals("LIVE", after.getStatus());
        assertEquals(21, after.getCycleNumber());
        assertEquals(1, after.getCurrentInnings());
        assertEquals(4742L, after.getLastSeq());
        assertEquals(118, innAfter.getRuns());
        assertEquals(4, innAfter.getWickets());
        assertEquals("12.2", innAfter.getFormattedOvers());
    }

    @Test
    void pauseStopsTicksAndResumeFlipsPausedDbMatchBackToLive() {
        MatchEntity match = matchService.ensureDemoMatchExists("demo");
        match.setStatus("LIVE");
        matchRepository.save(match);
        simulatorService.setAutoPaused(false);

        long seqBefore = matchRepository.findById("demo").orElseThrow().getLastSeq();

        // Active tick advances sequence number
        simulatorService.scheduledTick();
        long seqAfterTick1 = matchRepository.findById("demo").orElseThrow().getLastSeq();
        assertEquals(seqBefore + 1, seqAfterTick1);

        // Pause via AdminService pauses both simulator and DB match status
        SimulatorStatusDto pausedStatus = adminService.setSimulatorPaused(true);
        assertTrue(pausedStatus.paused());
        assertFalse(pausedStatus.running());
        assertEquals("PAUSED", pausedStatus.matchStatus());

        // Tick while paused must NOT advance sequence or score
        simulatorService.scheduledTick();
        assertEquals(seqAfterTick1, matchRepository.findById("demo").orElseThrow().getLastSeq());

        // Resume via AdminService flips DB match back to LIVE even if it was PAUSED in DB
        SimulatorStatusDto resumedStatus = adminService.setSimulatorPaused(false);
        assertFalse(resumedStatus.paused());
        assertTrue(resumedStatus.running());
        assertEquals("LIVE", resumedStatus.matchStatus());

        // Next tick advances sequence number monotonically again
        simulatorService.scheduledTick();
        long seqAfterResume = matchRepository.findById("demo").orElseThrow().getLastSeq();
        assertEquals(seqAfterTick1 + 1, seqAfterResume);
    }
}
