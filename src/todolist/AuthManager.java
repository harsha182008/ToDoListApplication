package todolist;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Handles user registration, sign-in, salted password hashing, and session tokens.
 */
public class AuthManager {
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,24}$");

    public static class User {
        private final String username;
        private final String displayName;
        private final String salt;
        private final String passwordHash;

        public User(String username, String displayName, String salt, String passwordHash) {
            this.username = username;
            this.displayName = displayName;
            this.salt = salt;
            this.passwordHash = passwordHash;
        }

        public String getUsername() {
            return username;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getSalt() {
            return salt;
        }

        public String getPasswordHash() {
            return passwordHash;
        }
    }

    public static class AuthResult {
        private final boolean success;
        private final int statusCode;
        private final User user;
        private final String token;
        private final String error;

        private AuthResult(boolean success, int statusCode, User user, String token, String error) {
            this.success = success;
            this.statusCode = statusCode;
            this.user = user;
            this.token = token;
            this.error = error;
        }

        public static AuthResult ok(int statusCode, User user, String token) {
            return new AuthResult(true, statusCode, user, token, null);
        }

        public static AuthResult fail(int statusCode, String error) {
            return new AuthResult(false, statusCode, null, null, error);
        }

        public boolean isSuccess() {
            return success;
        }

        public int getStatusCode() {
            return statusCode;
        }

        public User getUser() {
            return user;
        }

        public String getToken() {
            return token;
        }

        public String getError() {
            return error;
        }
    }

    private final Path usersPath;
    private final Map<String, User> users = new ConcurrentHashMap<>();
    private final Map<String, String> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public AuthManager(Path usersPath) {
        this.usersPath = usersPath;
        loadUsers();
    }

    public synchronized AuthResult signUp(String rawUsername, String rawDisplayName, String password) {
        String username = rawUsername == null ? "" : rawUsername.trim().toLowerCase();
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            return AuthResult.fail(400,
                    "Username must be 3-24 characters using only letters, numbers, or underscores.");
        }
        if (users.containsKey(username)) {
            return AuthResult.fail(409, "That username is already taken.");
        }
        if (password == null || password.length() < 4) {
            return AuthResult.fail(400, "Password must be at least 4 characters long.");
        }

        String displayName = (rawDisplayName == null || rawDisplayName.trim().isEmpty())
                ? username
                : rawDisplayName.trim().replace("\r", " ").replace("\n", " ");
        if (displayName.length() > 36) {
            displayName = displayName.substring(0, 36);
        }

        String salt = generateSalt();
        String hash = hashPassword(salt, password);
        User user = new User(username, displayName, salt, hash);
        users.put(username, user);
        saveUsers();

        String token = createSession(username);
        return AuthResult.ok(201, user, token);
    }

    public AuthResult signIn(String rawUsername, String password) {
        String username = rawUsername == null ? "" : rawUsername.trim().toLowerCase();
        if (username.isEmpty() || password == null || password.isEmpty()) {
            return AuthResult.fail(400, "Username and password are required.");
        }
        User user = users.get(username);
        if (user == null) {
            return AuthResult.fail(401, "Invalid username or password.");
        }
        byte[] expected = Base64.getDecoder().decode(user.getPasswordHash());
        byte[] actual = Base64.getDecoder().decode(hashPassword(user.getSalt(), password));
        if (!MessageDigest.isEqual(expected, actual)) {
            return AuthResult.fail(401, "Invalid username or password.");
        }
        String token = createSession(username);
        return AuthResult.ok(200, user, token);
    }

    public User getUserForToken(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        String username = sessions.get(token);
        if (username == null) {
            return null;
        }
        return users.get(username);
    }

    public void logout(String token) {
        if (token != null && !token.isEmpty()) {
            sessions.remove(token);
        }
    }

    private String createSession(String username) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, username);
        return token;
    }

    private String generateSalt() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static String hashPassword(String salt, String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(Base64.getDecoder().decode(salt));
            byte[] hashed = digest.digest(password.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private void loadUsers() {
        users.clear();
        if (usersPath == null || !Files.exists(usersPath)) {
            return;
        }
        try (BufferedReader reader = Files.newBufferedReader(usersPath, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                String[] parts = line.split("\\|", 4);
                if (parts.length == 4) {
                    String username = parts[0].trim().toLowerCase();
                    String salt = parts[1].trim();
                    String hash = parts[2].trim();
                    String displayName = unescape(parts[3]);
                    users.put(username, new User(username, displayName, salt, hash));
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not load users: " + e.getMessage());
        }
    }

    private void saveUsers() {
        if (usersPath == null) {
            return;
        }
        try {
            Path parent = usersPath.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            try (BufferedWriter writer = Files.newBufferedWriter(usersPath, StandardCharsets.UTF_8)) {
                for (User user : users.values()) {
                    writer.write(user.getUsername() + "|" + user.getSalt() + "|"
                            + user.getPasswordHash() + "|" + escape(user.getDisplayName()));
                    writer.newLine();
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not save users: " + e.getMessage());
        }
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\")
                   .replace("|", "\\p")
                   .replace("\r", " ")
                   .replace("\n", " ");
    }

    private static String unescape(String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                char next = text.charAt(i + 1);
                if (next == '\\') {
                    sb.append('\\');
                    i++;
                    continue;
                } else if (next == 'p') {
                    sb.append('|');
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
