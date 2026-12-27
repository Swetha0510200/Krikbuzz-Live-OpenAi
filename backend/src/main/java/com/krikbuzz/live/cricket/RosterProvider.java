package com.krikbuzz.live.cricket;

import java.util.List;

/**
 * Original fictional franchise rosters for Krikbuzz Live demo matches.
 */
public final class RosterProvider {

    public static final String DEMO_MATCH_ID = "demo";
    public static final String TEAM_A = "Mumbai Mavericks";
    public static final String TEAM_A_SHORT = "MMV";
    public static final String TEAM_B = "Bengaluru Blazers";
    public static final String TEAM_B_SHORT = "BLZ";
    public static final String VENUE = "Wankhede Velocity Arena, Mumbai";

    private static final List<String> TEAM_A_BATTERS = List.of(
            "Aarav Mehta",
            "Rohan Kulkarni",
            "Kabir Sharma",
            "Ishaan Deshmukh",
            "Devansh Joshi",
            "Nikhil Verma",
            "Pranav Iyer",
            "Siddharth Rao",
            "Karan Malhotra",
            "Yashwant Patil",
            "Tanmay Gill"
    );

    private static final List<String> TEAM_A_BOWLERS = List.of(
            "Karan Malhotra",
            "Yashwant Patil",
            "Tanmay Gill",
            "Siddharth Rao",
            "Pranav Iyer"
    );

    private static final List<String> TEAM_B_BATTERS = List.of(
            "Vikram Nair",
            "Arjun Reddy",
            "Aditya Menon",
            "Samir Kapoor",
            "Harshvardhan Das",
            "Raghav Sinha",
            "Varun Bhat",
            "Dhruv Khanna",
            "Omkar Sawant",
            "Chetan Gowda",
            "Nitin Hegde"
    );

    private static final List<String> TEAM_B_BOWLERS = List.of(
            "Omkar Sawant",
            "Chetan Gowda",
            "Nitin Hegde",
            "Dhruv Khanna",
            "Varun Bhat"
    );

    private RosterProvider() {}

    public static List<String> getBatters(String teamName) {
        if (TEAM_A.equalsIgnoreCase(teamName)) {
            return TEAM_A_BATTERS;
        }
        if (TEAM_B.equalsIgnoreCase(teamName)) {
            return TEAM_B_BATTERS;
        }
        // Custom matches created by Admin get distinct squads hashed deterministically from team name.
        return Math.floorMod(teamName == null ? 0 : teamName.trim().toLowerCase().hashCode(), 2) == 0
                ? TEAM_A_BATTERS
                : TEAM_B_BATTERS;
    }

    public static List<String> getBowlers(String teamName) {
        if (TEAM_A.equalsIgnoreCase(teamName)) {
            return TEAM_A_BOWLERS;
        }
        if (TEAM_B.equalsIgnoreCase(teamName)) {
            return TEAM_B_BOWLERS;
        }
        return Math.floorMod(teamName == null ? 0 : teamName.trim().toLowerCase().hashCode(), 2) == 0
                ? TEAM_A_BOWLERS
                : TEAM_B_BOWLERS;
    }

    public static String pickNextBowler(String teamName, int overNumber) {
        List<String> bowlers = getBowlers(teamName);
        int idx = Math.floorMod(overNumber - 1, bowlers.size());
        return bowlers.get(idx);
    }
}
