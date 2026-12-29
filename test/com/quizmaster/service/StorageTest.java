package com.quizmaster.service;

import com.quizmaster.model.QuizResult;
import com.quizmaster.model.UserProfile;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Checks that damaged data files are noticed and kept. No test library needed, run test.bat.
 */
public class StorageTest {

    private static int failed = 0;

    public static void main(String[] args) throws IOException {
        rejectsBrokenJson();
        readsWhatItWrites();
        keepsTruncatedAccounts();
        keepsTruncatedProfile();
        keepsTruncatedHistory();
        skipsBrokenQuestionBank();

        System.out.println(failed == 0 ? "All checks passed" : failed + " check(s) failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void rejectsBrokenJson() {
        String full = "[{\"name\":\"a\\u0041\\n\",\"n\":-1.5e2,\"ok\":true,\"none\":null,\"list\":[1,2]}]";
        check("full JSON parses", JsonParser.parseArray(full).size() == 1);
        boolean allRejected = true;
        for (int i = 1; i < full.length(); i++) {
            if (!isRejected(full.substring(0, i))) {
                System.err.println("  accepted: " + full.substring(0, i));
                allRejected = false;
            }
        }
        check("every truncated version is rejected", allRejected);
        for (String bad : new String[] {"{} x", "[1,]", "{\"a\" 1}", "{a:1}", "tru", "nul", "[1 2]", "{\"a\":\"\\u00zz\"}"}) {
            check("rejected: " + bad, isRejected(bad));
        }
        check("empty input is null", JsonParser.parse("  ") == null);
    }

    private static void readsWhatItWrites() {
        Map<String, Object> map = Map.of("text", "quote \" slash \\ tab \t line \n \u00e9", "n", 42, "list", List.of(1, "two", true));
        check("compact round trip", JsonParser.parse(JsonParser.toJson(map)).equals(map));
        check("pretty round trip", JsonParser.parse(JsonParser.toPrettyJson(map)).equals(map));
    }

    private static void keepsTruncatedAccounts() throws IOException {
        Path root = Files.createTempDirectory("quizmaster");
        StorageService storage = new StorageService(root);
        storage.register("ann", "Ann", "secret1");
        storage.register("bob", "Bob", "secret2");

        String damaged = truncate(root.resolve("users/users.json"));
        new StorageService(root);
        check("truncated accounts are kept", keptCopy(root.resolve("users"), "users.damaged-").equals(damaged));
    }

    private static void keepsTruncatedProfile() throws IOException {
        Path root = Files.createTempDirectory("quizmaster");
        StorageService storage = new StorageService(root);
        storage.register("ann", "Ann", "secret1");
        UserProfile profile = storage.loadProfile();
        profile.setTotalQuizzes(12);
        storage.saveProfile(profile);
        check("profile round trip", storage.loadProfile().getTotalQuizzes() == 12);

        Path file;
        try (Stream<Path> files = Files.list(root.resolve("users"))) {
            file = files.filter(f -> f.getFileName().toString().contains("ann")).findFirst().get();
        }
        String damaged = truncate(file);
        storage.loadProfile();
        UserProfile empty = storage.loadProfile();
        check("a damaged profile still names the user", "ann".equals(empty.getUsername()));
        storage.saveProfile(empty);
        check("truncated profile is kept once", keptCopy(root.resolve("users"), "ann.damaged-").equals(damaged));
    }

    private static void keepsTruncatedHistory() throws IOException {
        Path root = Files.createTempDirectory("quizmaster");
        StorageService storage = new StorageService(root);
        storage.register("ann", "Ann", "secret1");
        for (int i = 0; i < 3; i++) {
            QuizResult result = new QuizResult();
            result.setId("r" + i);
            storage.saveResult(result);
        }
        check("history round trip", storage.loadHistory().size() == 3);

        String damaged = truncate(root.resolve("history/history_ann.json"));
        storage.saveResult(new QuizResult());
        check("truncated history is kept", keptCopy(root.resolve("history"), "history_ann.damaged-").equals(damaged));
    }

    private static void skipsBrokenQuestionBank() throws IOException {
        Path dir = Files.createTempDirectory("quizmaster");
        Files.writeString(dir.resolve("a.json"), "{\"category\":\"Broken\",\"questions\":[{");
        Files.writeString(dir.resolve("b.json"), "{\"category\":\"Good\",\"questions\":[]}");
        check("other question banks still load",
            new QuestionBankService(dir).getCategories().equals(List.of("Good")));
    }

    /** Cuts the file in half, like a crash in the middle of a write, and returns what is left. */
    private static String truncate(Path file) throws IOException {
        String content = Files.readString(file);
        String half = content.substring(0, content.length() / 2);
        Files.writeString(file, half);
        return half;
    }

    /** Returns the content of the only kept copy, or a message if there isn't exactly one. */
    private static String keptCopy(Path dir, String namePart) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> kept = files.filter(f -> f.getFileName().toString().contains(namePart)).toList();
            return kept.size() == 1 ? Files.readString(kept.get(0)) : kept.size() + " copies";
        }
    }

    private static boolean isRejected(String json) {
        try {
            JsonParser.parse(json);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "ok      " : "FAILED  ") + name);
        if (!ok) failed++;
    }
}
