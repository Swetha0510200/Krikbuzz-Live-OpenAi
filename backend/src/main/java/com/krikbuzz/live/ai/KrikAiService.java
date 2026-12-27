package com.krikbuzz.live.ai;

import com.krikbuzz.live.dto.FeatureDtos.AskResponse;
import com.krikbuzz.live.dto.FeatureDtos.InningsSummaryDto;
import com.krikbuzz.live.dto.FeatureDtos.LeaderboardEntryDto;
import com.krikbuzz.live.dto.MatchDtos.BatterStatDto;
import com.krikbuzz.live.dto.MatchDtos.BowlerStatDto;
import com.krikbuzz.live.dto.MatchDtos.MatchAnalyticsDto;
import com.krikbuzz.live.dto.MatchDtos.OverSummaryDto;
import com.krikbuzz.live.entity.BallEntity;
import com.krikbuzz.live.entity.InningsEntity;
import com.krikbuzz.live.entity.InningsSummaryEntity;
import com.krikbuzz.live.entity.MatchEntity;
import com.krikbuzz.live.exception.ApiException;
import com.krikbuzz.live.repository.BallRepository;
import com.krikbuzz.live.repository.InningsRepository;
import com.krikbuzz.live.repository.InningsSummaryRepository;
import com.krikbuzz.live.repository.MatchRepository;
import com.krikbuzz.live.service.BallService;
import com.krikbuzz.live.service.MatchEventService;
import com.krikbuzz.live.service.MatchStatsService;
import com.krikbuzz.live.service.PredictionService;
import com.krikbuzz.live.websocket.MatchEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KRIK AI services:
 * 1. Asynchronous single-line ball commentary (never blocks live scoreboard/WS feed).
 * 2. Grounded Ask the Match Q&A with player lookups, number validation, and explicit refusal.
 * 3. Bonus G2: AI Innings Summary persisted with EXACTLY 3 factual highlights.
 */
@Service
public class KrikAiService {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\b\\d+(?:\\.\\d+)?\\b");

    private static final String COMMENTARY_SYSTEM_PROMPT = """
            You are KRIK AI, an energetic, concise cricket commentator.
            Write EXACTLY one crisp commentary sentence (max 24 words) describing ONLY the ball data provided.
            NEVER invent runs, wickets, players, speeds, or events not present in the facts.
            """;

    private static final String ASK_SYSTEM_PROMPT = """
            You are KRIK AI, the match analyst for Krikbuzz Live.
            Answer the user's question using ONLY the verified match facts provided below.
            Rules:
            1. Never invent or guess any number, player, weather detail, or stat not in the facts.
            2. If the facts do not contain what is asked, state clearly that this information is unavailable in the match database.
            3. Keep the answer concise, helpful, and easy to read (1-4 sentences).
            """;

    private static final String INNINGS_SUMMARY_SYSTEM_PROMPT = """
            You are KRIK AI summarizing a completed cricket innings.
            Return EXACTLY 3 short factual highlight lines separated by newlines (no numbering or bullets).
            Use ONLY the verified facts provided. NEVER invent numbers or player names.
            """;

    private final LlmClient llmClient;
    private final MatchRepository matchRepository;
    private final InningsRepository inningsRepository;
    private final InningsSummaryRepository inningsSummaryRepository;
    private final BallRepository ballRepository;
    private final MatchStatsService matchStatsService;
    private final PredictionService predictionService;
    private final BallService ballService;
    private final MatchEventService matchEventService;
    private final MatchEventPublisher eventPublisher;

    public KrikAiService(
            LlmClient llmClient,
            MatchRepository matchRepository,
            InningsRepository inningsRepository,
            InningsSummaryRepository inningsSummaryRepository,
            BallRepository ballRepository,
            MatchStatsService matchStatsService,
            PredictionService predictionService,
            BallService ballService,
            MatchEventService matchEventService,
            MatchEventPublisher eventPublisher) {
        this.llmClient = llmClient;
        this.matchRepository = matchRepository;
        this.inningsRepository = inningsRepository;
        this.inningsSummaryRepository = inningsSummaryRepository;
        this.ballRepository = ballRepository;
        this.matchStatsService = matchStatsService;
        this.predictionService = predictionService;
        this.ballService = ballService;
        this.matchEventService = matchEventService;
        this.eventPublisher = eventPublisher;
    }

    @Async("aiCommentaryExecutor")
    public void generateCommentaryAsync(BallEntity ballSnapshot) {
        if (!llmClient.isConfigured()) {
            return;
        }
        String ballFacts = String.format(
                "Innings %d, Over %d.%d | Bowler: %s | Batter: %s | Batter Runs: %d | Extra Runs: %d (%s) | Total Runs: %d | Wicket: %s (%s) | Score after ball: %d/%d (%s overs)",
                ballSnapshot.getInningsNumber(),
                ballSnapshot.getOverNumber() - 1,
                ballSnapshot.getBallInOver(),
                ballSnapshot.getBowler(),
                ballSnapshot.getBatter(),
                ballSnapshot.getRunsBatter(),
                ballSnapshot.getRunsExtras(),
                ballSnapshot.getExtraType(),
                ballSnapshot.getRunsTotal(),
                ballSnapshot.isWicket(),
                ballSnapshot.getWicketType() == null ? "none" : ballSnapshot.getWicketType(),
                ballSnapshot.getScoreRuns(),
                ballSnapshot.getScoreWickets(),
                ballSnapshot.getScoreOvers()
        );

        Optional<String> aiLine = llmClient.complete(COMMENTARY_SYSTEM_PROMPT, ballFacts, 0.3, 70);
        if (aiLine.isPresent()) {
            String cleanLine = aiLine.get().replace("\n", " ").trim();
            if (!cleanLine.isEmpty() && containsOnlyAllowedNumbers(cleanLine, ballFacts)) {
                ballService.updateCommentary(ballSnapshot.getId(), cleanLine, "AI");
                matchEventService.updateBallCommentaryInEvent(
                        ballSnapshot.getMatchId(), ballSnapshot.getSeq(), cleanLine, "AI");
                Map<String, Object> update = new LinkedHashMap<>();
                update.put("type", "commentary");
                update.put("matchId", ballSnapshot.getMatchId());
                update.put("seq", ballSnapshot.getSeq());
                update.put("commentary", cleanLine);
                update.put("aiCommentaryStatus", "AI");
                eventPublisher.publishObject(ballSnapshot.getMatchId(), "commentary", update);
            }
        }
    }

    @Async("aiCommentaryExecutor")
    public void generateInningsSummaryAsync(String matchId, int cycleNumber, int inningsNumber) {
        try {
            InningsSummaryDto dto = generateAndPersistInningsSummary(matchId, cycleNumber, inningsNumber);
            if (dto != null) {
                eventPublisher.publishObject(matchId, "innings_summary", dto);
            }
        } catch (Exception ignored) {
            // Never disrupt the live match engine on async summary errors.
        }
    }

    @Transactional
    public InningsSummaryDto generateAndPersistInningsSummary(String matchId, int cycleNumber, int inningsNumber) {
        Optional<InningsSummaryEntity> existing = inningsSummaryRepository
                .findByMatchIdAndCycleNumberAndInningsNumber(matchId, cycleNumber, inningsNumber);
        if (existing.isPresent()) {
            return toSummaryDto(existing.get());
        }

        InningsEntity inn = inningsRepository
                .findByMatchIdAndCycleNumberAndInningsNumber(matchId, cycleNumber, inningsNumber)
                .orElse(null);
        if (inn == null) {
            return null;
        }
        MatchAnalyticsDto analytics = matchStatsService.getAnalytics(matchId);

        List<BatterStatDto> teamBatters = analytics.batters().stream()
                .filter(b -> inn.getBattingTeam().equalsIgnoreCase(b.team()))
                .toList();
        List<BowlerStatDto> oppBowlers = analytics.bowlers().stream()
                .filter(b -> inn.getBowlingTeam().equalsIgnoreCase(b.team()))
                .toList();
        List<OverSummaryDto> innOvers = analytics.overs().stream()
                .filter(o -> o.innings() == inningsNumber)
                .toList();

        String h1 = !teamBatters.isEmpty()
                ? String.format("%s top-scored with %d off %d balls (%d fours, %d sixes, SR %.2f).",
                        teamBatters.get(0).name(), teamBatters.get(0).runs(), teamBatters.get(0).balls(),
                        teamBatters.get(0).fours(), teamBatters.get(0).sixes(), teamBatters.get(0).strikeRate())
                : String.format("%s finished on %d/%d in %s overs.",
                        inn.getBattingTeam(), inn.getRuns(), inn.getWickets(), inn.getFormattedOvers());

        String h2 = !oppBowlers.isEmpty()
                ? String.format("%s led %s's bowling attack with %d/%d in %s overs (econ %.2f).",
                        oppBowlers.get(0).name(), inn.getBowlingTeam(), oppBowlers.get(0).wickets(),
                        oppBowlers.get(0).runsConceded(), oppBowlers.get(0).overs(), oppBowlers.get(0).economy())
                : String.format("%s conceded %d extras across the innings.", inn.getBowlingTeam(), inn.getExtras());

        OverSummaryDto bestOver = innOvers.stream()
                .max(Comparator.comparingInt(OverSummaryDto::runs))
                .orElse(null);
        String h3 = bestOver != null
                ? String.format("Biggest over: Over %d yielded %d runs (%d wicket(s)) against %s; boundary count: %d fours and %d sixes.",
                        bestOver.over(), bestOver.runs(), bestOver.wickets(), bestOver.bowler(), inn.getFours(), inn.getSixes())
                : String.format("Boundary tally: %d fours, %d sixes, and %d extras in %s overs.",
                        inn.getFours(), inn.getSixes(), inn.getExtras(), inn.getFormattedOvers());

        String provider = "deterministic-sql";
        String factsBlock = String.join("\n", h1, h2, h3,
                String.format("Total: %s %d/%d in %s overs (RR %.2f).",
                        inn.getBattingTeam(), inn.getRuns(), inn.getWickets(), inn.getFormattedOvers(), inn.getRunRate()));

        if (llmClient.isConfigured()) {
            Optional<String> polished = llmClient.complete(INNINGS_SUMMARY_SYSTEM_PROMPT, factsBlock, 0.2, 180);
            if (polished.isPresent()) {
                List<String> lines = Arrays.stream(polished.get().split("\\r?\\n"))
                        .map(String::trim)
                        .map(s -> s.replaceFirst("^[\\-•*\\d+.\\)]+\\s*", ""))
                        .filter(s -> !s.isBlank())
                        .toList();
                if (lines.size() == 3 && containsOnlyAllowedNumbers(String.join(" ", lines), factsBlock)) {
                    h1 = lines.get(0);
                    h2 = lines.get(1);
                    h3 = lines.get(2);
                    provider = llmClient.getActiveProviderName();
                }
            }
        }

        InningsSummaryEntity entity = new InningsSummaryEntity();
        entity.setMatchId(matchId);
        entity.setCycleNumber(cycleNumber);
        entity.setInningsNumber(inningsNumber);
        entity.setBattingTeam(inn.getBattingTeam());
        entity.setBowlingTeam(inn.getBowlingTeam());
        entity.setScoreRuns(inn.getRuns());
        entity.setScoreWickets(inn.getWickets());
        entity.setOvers(inn.getFormattedOvers());
        entity.setRunRate(inn.getRunRate());
        entity.setHeadline(String.format("Innings %d Complete: %s %d/%d (%s ov)",
                inningsNumber, inn.getBattingTeam(), inn.getRuns(), inn.getWickets(), inn.getFormattedOvers()));
        entity.setHighlight1(h1);
        entity.setHighlight2(h2);
        entity.setHighlight3(h3);
        entity.setProvider(provider);
        entity = inningsSummaryRepository.save(entity);
        return toSummaryDto(entity);
    }

    @Transactional(readOnly = true)
    public List<InningsSummaryDto> getSummaries(String matchId) {
        return inningsSummaryRepository.findByMatchIdOrderByCycleNumberDescInningsNumberDesc(matchId)
                .stream()
                .map(this::toSummaryDto)
                .toList();
    }

    private InningsSummaryDto toSummaryDto(InningsSummaryEntity e) {
        return new InningsSummaryDto(
                "innings_summary",
                e.getId(),
                e.getMatchId(),
                e.getCycleNumber(),
                e.getInningsNumber(),
                e.getBattingTeam(),
                e.getBowlingTeam(),
                e.getScoreRuns(),
                e.getScoreWickets(),
                e.getOvers(),
                e.getRunRate(),
                e.getHeadline(),
                List.of(e.getHighlight1(), e.getHighlight2(), e.getHighlight3()),
                e.getProvider(),
                e.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public AskResponse askMatch(String matchId, String questionRaw) {
        String question = questionRaw == null ? "" : questionRaw.trim();
        if (question.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_QUESTION", "Question cannot be empty");
        }

        MatchEntity match = matchRepository.findById(matchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MATCH_NOT_FOUND", "Match not found"));

        List<InningsEntity> inningsList = inningsRepository
                .findByMatchIdAndCycleNumberOrderByInningsNumberAsc(matchId, match.getCycleNumber());
        InningsEntity active = inningsList.stream()
                .filter(i -> i.getInningsNumber() == match.getCurrentInnings())
                .findFirst()
                .orElse(null);
        MatchAnalyticsDto analytics = matchStatsService.getAnalytics(matchId);
        List<BallEntity> recentBalls = ballRepository
                .findByMatchIdAndCycleNumberOrderBySeqAsc(matchId, match.getCycleNumber());
        List<LeaderboardEntryDto> leaderboard = predictionService.getLeaderboard(matchId);

        List<String> facts = buildGroundedFacts(match, active, inningsList, analytics, recentBalls, leaderboard);
        String factsBlob = String.join("\n", facts);
        String qLower = question.toLowerCase(Locale.ROOT);

        // Explicitly refuse questions about data not stored in our match database.
        if (isUnavailableTopic(qLower)) {
            return new AskResponse(
                    "I cannot answer that because that information is unavailable in the Krikbuzz Live match database. I can only answer using recorded scores, overs, wickets, batter/bowler stats, momentum, commentary, and leaderboard data.",
                    "grounded-refusal",
                    facts.subList(0, Math.min(3, facts.size()))
            );
        }

        if (llmClient.isConfigured()) {
            String userPrompt = "Verified Match Facts:\n- " + String.join("\n- ", facts)
                    + "\n\nUser Question: " + question;
            Optional<String> llmAnswer = llmClient.complete(ASK_SYSTEM_PROMPT, userPrompt, 0.1, 220);
            if (llmAnswer.isPresent()) {
                String candidate = llmAnswer.get().trim();
                // Guardrail: reject LLM responses introducing numbers absent from verified DB facts.
                if (containsOnlyAllowedNumbers(candidate, factsBlob + " " + question)) {
                    return new AskResponse(candidate, llmClient.getActiveProviderName(), facts);
                }
            }
        }

        String deterministicAnswer = buildDeterministicAnswer(qLower, match, active, analytics, recentBalls, leaderboard);
        return new AskResponse(deterministicAnswer, "deterministic-sql", facts);
    }

    /**
     * Validates that every numeric literal emitted by an LLM matches a number in the retrieved
     * database facts (normalizing trailing zeroes like 12.0 == 12), preventing hallucinated stats.
     */
    public boolean containsOnlyAllowedNumbers(String candidate, String verifiedFacts) {
        Set<String> allowed = new HashSet<>();
        Matcher factMatcher = NUMBER_PATTERN.matcher(verifiedFacts);
        while (factMatcher.find()) {
            allowed.add(normalizeNumber(factMatcher.group()));
        }
        Matcher candMatcher = NUMBER_PATTERN.matcher(candidate);
        while (candMatcher.find()) {
            String num = normalizeNumber(candMatcher.group());
            if (!allowed.contains(num)) {
                return false;
            }
        }
        return true;
    }

    private String normalizeNumber(String raw) {
        try {
            return new java.math.BigDecimal(raw).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException ex) {
            return raw;
        }
    }

    private boolean isUnavailableTopic(String q) {
        return q.contains("weather") || q.contains("rain") || q.contains("temperature")
                || q.contains("humidity") || q.contains("umpire") || q.contains("referee")
                || q.contains("salary") || q.contains("contract") || q.contains("injury")
                || q.contains("age of") || q.contains("wife") || q.contains("capacity")
                || q.contains("ticket") || q.contains("pitch report") || q.contains("hawk-eye")
                || q.contains("bowling speed") || q.contains("km/h") || q.contains("mph")
                || q.contains("net worth") || q.contains("coach") || q.contains("attendance");
    }

    private List<String> buildGroundedFacts(
            MatchEntity match,
            InningsEntity active,
            List<InningsEntity> inningsList,
            MatchAnalyticsDto analytics,
            List<BallEntity> balls,
            List<LeaderboardEntryDto> leaderboard) {
        List<String> facts = new ArrayList<>();
        facts.add("Match: " + match.getTitle() + " (ID: " + match.getId() + ", Venue: " + match.getVenue() + ", Status: " + match.getStatus() + ")");
        facts.add("Toss: " + match.getTossInfo());

        for (InningsEntity inn : inningsList) {
            facts.add(String.format("Innings %d: %s scored %d/%d in %s overs (RR %.2f, Extras %d, 4s: %d, 6s: %d, Status: %s)",
                    inn.getInningsNumber(), inn.getBattingTeam(), inn.getRuns(), inn.getWickets(),
                    inn.getFormattedOvers(), inn.getRunRate(), inn.getExtras(), inn.getFours(), inn.getSixes(), inn.getStatus()));
        }

        if (active != null) {
            facts.add("Current striker: " + active.getCurrentStriker()
                    + ", Non-striker: " + active.getCurrentNonStriker()
                    + ", Current bowler: " + active.getCurrentBowler());
        }
        if (match.getCurrentInnings() == 2 && match.getTargetScore() != null && active != null) {
            int need = Math.max(0, match.getTargetScore() - active.getRuns());
            int rem = Math.max(0, match.getTotalOvers() * 6 - active.getLegalBalls());
            facts.add("Target: " + match.getTargetScore() + ", Runs required: " + need + ", Balls remaining: " + rem);
        }
        if ("COMPLETED".equals(match.getStatus()) && match.getWinner() != null) {
            facts.add("Result: " + match.getWinner() + " won by " + match.getWinMargin());
        }
        for (BatterStatDto b : analytics.batters().stream().limit(5).toList()) {
            facts.add(String.format("Batter %s (%s): %d runs off %d balls (%d fours, %d sixes, SR %.2f, %s)",
                    b.name(), b.team(), b.runs(), b.balls(), b.fours(), b.sixes(), b.strikeRate(),
                    b.out() ? "out" : "not out"));
        }
        for (BowlerStatDto bw : analytics.bowlers().stream().limit(5).toList()) {
            facts.add(String.format("Bowler %s (%s): %d wickets for %d runs in %s overs (Econ %.2f)",
                    bw.name(), bw.team(), bw.wickets(), bw.runsConceded(), bw.overs(), bw.economy()));
        }
        facts.add("Momentum: " + analytics.momentumTeam() + " — " + analytics.momentumSummary());
        facts.add("Total recorded deliveries in current cycle: " + balls.size());

        if (!analytics.overs().isEmpty()) {
            OverSummaryDto lastOver = analytics.overs().get(analytics.overs().size() - 1);
            facts.add(String.format("Latest over (Innings %d, Over %d): %d runs, %d wicket(s), bowled by %s, outcomes [%s]",
                    lastOver.innings(), lastOver.over(), lastOver.runs(), lastOver.wickets(),
                    lastOver.bowler(), String.join(", ", lastOver.symbols())));
        }
        if (!leaderboard.isEmpty()) {
            LeaderboardEntryDto leader = leaderboard.get(0);
            facts.add(String.format("Prediction leaderboard leader: %s with %d points (%d exact hits, %.1f%% accuracy)",
                    leader.name(), leader.totalPoints(), leader.exactHits(), leader.accuracy()));
        }
        return facts;
    }

    private String buildDeterministicAnswer(
            String q,
            MatchEntity match,
            InningsEntity active,
            MatchAnalyticsDto analytics,
            List<BallEntity> balls,
            List<LeaderboardEntryDto> leaderboard) {

        if (balls.isEmpty() || active == null) {
            return match.getTitle() + " is live at " + match.getVenue()
                    + ", and no deliveries have been recorded in the current cycle yet.";
        }

        // Player-specific lookup (e.g. "How many runs did Aarav Mehta score?")
        for (BatterStatDto b : analytics.batters()) {
            String full = b.name().toLowerCase(Locale.ROOT);
            String first = full.split(" ")[0];
            String last = full.contains(" ") ? full.substring(full.lastIndexOf(' ') + 1) : full;
            if (q.contains(full) || (last.length() >= 4 && q.contains(last)) || (q.contains(first) && q.contains("run"))) {
                return String.format("%s (%s) has scored %d run(s) off %d ball(s) (%d fours, %d sixes, strike rate %.2f, %s).",
                        b.name(), b.team(), b.runs(), b.balls(), b.fours(), b.sixes(), b.strikeRate(),
                        b.out() ? "out: " + b.dismissal() : "not out");
            }
        }
        for (BowlerStatDto bw : analytics.bowlers()) {
            String full = bw.name().toLowerCase(Locale.ROOT);
            String last = full.contains(" ") ? full.substring(full.lastIndexOf(' ') + 1) : full;
            if (q.contains(full) || (last.length() >= 4 && q.contains(last))) {
                return String.format("%s (%s) has figures of %d/%d in %s overs (economy %.2f).",
                        bw.name(), bw.team(), bw.wickets(), bw.runsConceded(), bw.overs(), bw.economy());
            }
        }

        if (q.contains("who is bowling") || q.contains("current bowler")) {
            return String.format("%s is currently bowling for %s against %s and %s.",
                    active.getCurrentBowler(), active.getBowlingTeam(),
                    active.getCurrentStriker(), active.getCurrentNonStriker());
        }

        if (q.contains("who is batting") || q.contains("on strike") || q.contains("current batter")) {
            return String.format("%s (striker) and %s (non-striker) are currently batting for %s.",
                    active.getCurrentStriker(), active.getCurrentNonStriker(), active.getBattingTeam());
        }

        if (q.contains("top scorer") || q.contains("highest scorer") || q.contains("most runs") || q.contains("best batter")) {
            BatterStatDto ts = analytics.topScorer();
            if (ts == null) return "No batting data is available yet.";
            return String.format("%s (%s) is the top scorer with %d runs off %d balls (SR %.2f, %d fours, %d sixes).",
                    ts.name(), ts.team(), ts.runs(), ts.balls(), ts.strikeRate(), ts.fours(), ts.sixes());
        }

        if (q.contains("top bowler") || q.contains("most wickets") || q.contains("best bowler") || q.contains("leading wicket")) {
            BowlerStatDto tb = analytics.topBowler();
            if (tb == null) return "No bowling figures are available yet.";
            return String.format("%s (%s) leads the bowling with %d wicket(s) for %d runs in %s overs (economy %.2f).",
                    tb.name(), tb.team(), tb.wickets(), tb.runsConceded(), tb.overs(), tb.economy());
        }

        if (q.contains("how many wickets") || q.contains("wickets have fallen") || q.contains("wickets lost")) {
            return String.format("%s have lost %d wicket(s) in innings %d (score: %d/%d in %s overs).",
                    active.getBattingTeam(), active.getWickets(), active.getInningsNumber(),
                    active.getRuns(), active.getWickets(), active.getFormattedOvers());
        }

        if (q.contains("run rate") || q.contains("crr") || q.contains("rrr")) {
            String base = String.format("The current run rate for %s is %.2f (%d/%d in %s overs).",
                    active.getBattingTeam(), active.getRunRate(), active.getRuns(), active.getWickets(), active.getFormattedOvers());
            if (match.getCurrentInnings() == 2 && match.getTargetScore() != null) {
                int need = Math.max(0, match.getTargetScore() - active.getRuns());
                int rem = Math.max(0, match.getTotalOvers() * 6 - active.getLegalBalls());
                if (rem > 0) {
                    double rrr = Math.round(((double) need * 6.0 / rem) * 100.0) / 100.0;
                    base += String.format(" Required run rate is %.2f (%d needed off %d balls).", rrr, need, rem);
                }
            }
            return base;
        }

        if (q.contains("required") || q.contains("target") || q.contains("need to win") || q.contains("chase")) {
            if (match.getCurrentInnings() == 2 && match.getTargetScore() != null) {
                int need = Math.max(0, match.getTargetScore() - active.getRuns());
                int rem = Math.max(0, match.getTotalOvers() * 6 - active.getLegalBalls());
                return String.format("%s need %d more run(s) from %d ball(s) to chase the target of %d.",
                        active.getBattingTeam(), need, rem, match.getTargetScore());
            }
            return "This is still the first innings — no target has been set yet. "
                    + active.getBattingTeam() + " are currently " + active.getRuns() + "/" + active.getWickets()
                    + " after " + active.getFormattedOvers() + " overs.";
        }

        if (q.contains("last over") || q.contains("previous over") || q.contains("recent over")) {
            if (analytics.overs().isEmpty()) return "No overs have been recorded yet.";
            OverSummaryDto lo = analytics.overs().get(analytics.overs().size() - 1);
            return String.format("Innings %d, Over %d (bowled by %s): %d run(s), %d wicket(s), ball-by-ball [%s].",
                    lo.innings(), lo.over(), lo.bowler(), lo.runs(), lo.wickets(), String.join(", ", lo.symbols()));
        }

        if (q.contains("momentum") || q.contains("who is winning") || q.contains("advantage")) {
            return analytics.momentumSummary();
        }

        if (q.contains("leaderboard") || q.contains("leading fan") || q.contains("top predictor")) {
            if (leaderboard.isEmpty()) return "No predictions have been evaluated yet on the leaderboard.";
            LeaderboardEntryDto leader = leaderboard.get(0);
            return String.format("%s leads the prediction leaderboard with %d points (%d exact hits, %.1f%% accuracy).",
                    leader.name(), leader.totalPoints(), leader.exactHits(), leader.accuracy());
        }

        return analytics.recap();
    }
}
