package com.krikbuzz.live.ai;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Dedicated AI chat moderation service — kept strictly separate from commentary and Ask the Match.
 * Fails safely: even if the LLM provider is unconfigured or unavailable, the rule-based
 * moderation engine still blocks abusive, hateful, threatening, or spammy messages.
 */
@Service
public class ModerationService {

    public record ModerationDecision(
            boolean allowed,
            String reason,
            String provider
    ) {}

    private static final List<Pattern> BLOCKED_PATTERNS = List.of(
            Pattern.compile("\\b(idiot|stupid|moron|loser|bastard|bitch|fuck|fucking|shit|asshole|dick|slut|whore|cunt|retard|scum|trash)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(kill\\s+yourself|die\\s+you|i\\s+will\\s+kill|burn\\s+in\\s+hell|murder\\s+you|rape)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(hate\\s+all|go\\s+back\\s+to|terrorist|scammer|fraud)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(.)\\1{9,}"), // Excessive character spam
            Pattern.compile("https?://\\S+\\.(ru|tk|ml|ga|cf|xyz)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(<\\s*script|javascript\\s*:|on(error|load|click|mouseover)\\s*=)", Pattern.CASE_INSENSITIVE)
    );

    private static final String SYSTEM_PROMPT = """
            You are a strict live sports chat moderator.
            Evaluate the user chat message for profanity, insults, harassment, hate speech, threats, or spam.
            Respond with EXACTLY one line:
            ALLOW
            or
            BLOCK: <short reason>
            Do not add anything else.
            """;

    private final LlmClient llmClient;

    public ModerationService(LlmClient llmClient) {
        this.llmClient = llmClient;
    }

    public Optional<ModerationDecision> quickRuleCheck(String rawText) {
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty()) {
            return Optional.of(new ModerationDecision(false, "Message cannot be empty", "rule-based"));
        }
        return checkRules(text).map(reason -> new ModerationDecision(false, reason, "rule-based"));
    }

    public ModerationDecision moderate(String rawText) {
        Optional<ModerationDecision> ruleBlock = quickRuleCheck(rawText);
        if (ruleBlock.isPresent()) {
            return ruleBlock.get();
        }
        return moderateWithLlmIfConfigured(rawText == null ? "" : rawText.trim());
    }

    public ModerationDecision moderateWithLlmIfConfigured(String text) {
        // If an LLM is configured, perform contextual abuse moderation.
        if (llmClient.isConfigured()) {
            Optional<String> reply = llmClient.complete(SYSTEM_PROMPT, "Message: " + text, 0.0, 40);
            if (reply.isPresent()) {
                String verdict = reply.get().trim();
                String upper = verdict.toUpperCase(Locale.ROOT);
                if (upper.startsWith("BLOCK")) {
                    String reason = verdict.contains(":")
                            ? verdict.substring(verdict.indexOf(':') + 1).trim()
                            : "Abusive or inappropriate language detected";
                    return new ModerationDecision(false, reason, llmClient.getActiveProviderName());
                }
                if (upper.startsWith("ALLOW")) {
                    return new ModerationDecision(true, null, llmClient.getActiveProviderName());
                }
            }
            // LLM returned unexpected output or errored — fail safe using verified rule pass.
            return new ModerationDecision(true, null, "rule-based-fallback");
        }

        return new ModerationDecision(true, null, "rule-based");
    }

    private static final Pattern LEET_PATTERN = Pattern.compile("[@$!*0-9_]");

    private Optional<String> checkRules(String text) {
        String normalized = LEET_PATTERN.matcher(text).replaceAll(match -> switch (match.group()) {
            case "@" -> "a";
            case "$" -> "s";
            case "!" -> "i";
            case "0" -> "o";
            case "1" -> "i";
            default -> "";
        });

        for (Pattern p : BLOCKED_PATTERNS) {
            if (p.matcher(text).find() || p.matcher(normalized).find()) {
                return Optional.of("Message violates Krikbuzz Live community guidelines (abusive or spam content).");
            }
        }
        return Optional.empty();
    }
}
