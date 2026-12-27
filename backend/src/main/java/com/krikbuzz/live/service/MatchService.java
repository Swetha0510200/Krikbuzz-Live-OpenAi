package com.krikbuzz.live.service;

import com.krikbuzz.live.cricket.RosterProvider;
import com.krikbuzz.live.dto.MatchDtos.MatchSummaryDto;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.MatchEntity;
import com.krikbuzz.live.exception.ApiException;
import com.krikbuzz.live.repository.BallRepository;
import com.krikbuzz.live.repository.InningsRepository;
import com.krikbuzz.live.repository.MatchRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MatchService {

    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final BallRepository ballRepository;
    private final MatchMapper matchMapper;

    public MatchService(
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            BallRepository ballRepository,
            MatchMapper matchMapper) {
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.ballRepository = ballRepository;
        this.matchMapper = matchMapper;
    }

    @Transactional(readOnly = true)
    public List<MatchSummaryDto> getAllMatches() {
        return matchRepository.findAll().stream()
                .map(this::buildSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public MatchSummaryDto getMatch(String matchId) {
        MatchEntity match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND",
                        "Match not found: " + matchId));
        return buildSummary(match);
    }

    @Transactional
    public MatchEntity ensureDemoMatchExists(String matchId) {
        return matchRepository.findById(matchId).orElseGet(() -> {
            MatchEntity m = new MatchEntity();
            m.setId(matchId);
            m.setTitle(RosterProvider.TEAM_A + " vs " + RosterProvider.TEAM_B);
            m.setTeamA(RosterProvider.TEAM_A);
            m.setTeamAShort(RosterProvider.TEAM_A_SHORT);
            m.setTeamB(RosterProvider.TEAM_B);
            m.setTeamBShort(RosterProvider.TEAM_B_SHORT);
            m.setVenue(RosterProvider.VENUE);
            m.setFormat("T20");
            m.setTotalOvers(20);
            m.setTossInfo(RosterProvider.TEAM_A + " won the toss and elected to bat first");
            m.setStatus("LIVE");
            m.setCycleNumber(1);
            m.setCurrentInnings(1);
            m.setBattingTeam(RosterProvider.TEAM_A);
            m.setBowlingTeam(RosterProvider.TEAM_B);
            m.setLastSeq(0L);
            m.setCooldownTicks(0);
            m = matchRepository.save(m);

            createInitialInnings(m.getId(), 1, 1, RosterProvider.TEAM_A, RosterProvider.TEAM_B);
            return m;
        });
    }

    public InningsEntity createInitialInnings(
            String matchId, int cycleNumber, int inningsNumber, String battingTeam, String bowlingTeam) {
        InningsEntity inn = new InningsEntity();
        inn.setMatchId(matchId);
        inn.setCycleNumber(cycleNumber);
        inn.setInningsNumber(inningsNumber);
        inn.setBattingTeam(battingTeam);
        inn.setBowlingTeam(bowlingTeam);
        List<String> batters = RosterProvider.getBatters(battingTeam);
        inn.setCurrentStriker(batters.get(0));
        inn.setCurrentNonStriker(batters.get(1));
        inn.setCurrentBowler(RosterProvider.pickNextBowler(bowlingTeam, 1));
        inn.setNextBatterIndex(2);
        inn.setStatus("ACTIVE");
        return inningsRepository.save(inn);
    }

    private MatchSummaryDto buildSummary(MatchEntity m) {
        List<InningsEntity> inningsList = inningsRepository
                .findByMatchIdAndCycleNumberOrderByInningsNumberAsc(m.getId(), m.getCycleNumber());
        int currentOver = inningsList.stream()
                .filter(i -> i.getInningsNumber() == m.getCurrentInnings())
                .map(InningsEntity::getCurrentOverNumber)
                .findFirst()
                .orElse(1);
        long ballsInCurrentOver = ballRepository
                .countByMatchIdAndCycleNumberAndInningsNumberAndOverNumber(
                        m.getId(), m.getCycleNumber(), m.getCurrentInnings(), currentOver);
        return matchMapper.toMatchSummary(m, inningsList, ballsInCurrentOver);
    }
}
