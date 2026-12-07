package todolist;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight HTTP server exposing authentication, Trello-style board APIs, and static web assets.
 */
public class WebServer {
    private static final int DEFAULT_PORT = 8080;
    private static final String SESSION_COOKIE = "TODO_SESSION";
    private static final Path DATA_DIR = Paths.get("data");
    private static final Path USERS_PATH = DATA_DIR.resolve("users.txt");
    private static final Path WEB_ROOT = Paths.get("web").toAbsolutePath().normalize();
    private static final DateTimeFormatter JSON_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final Pattern COMPLETE_PATH_PATTERN =
            Pattern.compile("^/api/tasks/(\\d+)/complete$");
    private static final Pattern MOVE_PATH_PATTERN =
            Pattern.compile("^/api/tasks/(\\d+)/move$");
    private static final Pattern TASK_ID_PATH_PATTERN =
            Pattern.compile("^/api/tasks/(\\d+)$");

    private final AuthManager authManager;
    private final Map<String, TaskManager> userBoards = new ConcurrentHashMap<>();

    public WebServer(AuthManager authManager) {
        this.authManager = authManager;
    }

    public static void main(String[] args) throws IOException {
        int port = DEFAULT_PORT;
        String envPort = System.getenv("PORT");
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Invalid port '" + args[0] + "', using " + DEFAULT_PORT);
            }
        } else if (envPort != null && !envPort.trim().isEmpty()) {
            try {
                port = Integer.parseInt(envPort.trim());
            } catch (NumberFormatException e) {
                System.err.println("Invalid PORT env '" + envPort + "', using " + DEFAULT_PORT);
            }
        }

        AuthManager authManager = new AuthManager(USERS_PATH);
        WebServer app = new WebServer(authManager);

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", exchange -> sendJson(exchange, 200, "{\"status\":\"ok\"}"));
        server.createContext("/api/auth", app::handleAuthApi);
        server.createContext("/api/tasks", app::handleTasksApi);
        server.createContext("/", app::handleStatic);
        server.setExecutor(null);
        server.start();

        System.out.println("=========================================");
        System.out.println("  To-Do Board Web App running at:");
        System.out.println("  http://localhost:" + port);
        System.out.println("  Press Ctrl+C to stop the server.");
        System.out.println("=========================================");
    }

    private TaskManager getBoardForUser(AuthManager.User user) {
        return userBoards.computeIfAbsent(user.getUsername(), uname ->
                new TaskManager(DATA_DIR.resolve("tasks_" + uname + ".txt")));
    }

    private void handleAuthApi(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        String path = exchange.getRequestURI().getPath();

        if ("OPTIONS".equals(method)) {
            exchange.getResponseHeaders().set("Allow", "GET, POST, OPTIONS");
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        if ("/api/auth/me".equals(path)) {
            if (!"GET".equals(method)) {
                sendJson(exchange, 405, errorJson("Method not allowed."));
                return;
            }
            AuthManager.User user = getAuthenticatedUser(exchange);
            if (user == null) {
                sendJson(exchange, 401, "{\"authenticated\":false}");
                return;
            }
            sendJson(exchange, 200, userJson(user));
            return;
        }

        if ("/api/auth/signup".equals(path)) {
            if (!"POST".equals(method)) {
                sendJson(exchange, 405, errorJson("Method not allowed."));
                return;
            }
            String body = readBody(exchange.getRequestBody());
            String username = extractJsonStringField(body, "username");
            String displayName = extractJsonStringField(body, "displayName");
            String password = extractJsonStringField(body, "password");

            AuthManager.AuthResult result = authManager.signUp(username, displayName, password);
            if (!result.isSuccess()) {
                sendJson(exchange, result.getStatusCode(), errorJson(result.getError()));
                return;
            }
            setSessionCookie(exchange, result.getToken());
            sendJson(exchange, 201, userJson(result.getUser()));
            return;
        }

        if ("/api/auth/signin".equals(path)) {
            if (!"POST".equals(method)) {
                sendJson(exchange, 405, errorJson("Method not allowed."));
                return;
            }
            String body = readBody(exchange.getRequestBody());
            String username = extractJsonStringField(body, "username");
            String password = extractJsonStringField(body, "password");

            AuthManager.AuthResult result = authManager.signIn(username, password);
            if (!result.isSuccess()) {
                sendJson(exchange, result.getStatusCode(), errorJson(result.getError()));
                return;
            }
            setSessionCookie(exchange, result.getToken());
            sendJson(exchange, 200, userJson(result.getUser()));
            return;
        }

        if ("/api/auth/logout".equals(path)) {
            if (!"POST".equals(method)) {
                sendJson(exchange, 405, errorJson("Method not allowed."));
                return;
            }
            String token = getSessionToken(exchange);
            authManager.logout(token);
            clearSessionCookie(exchange);
            sendJson(exchange, 200, "{\"loggedOut\":true}");
            return;
        }

        sendJson(exchange, 404, errorJson("Auth endpoint not found."));
    }

    private void handleTasksApi(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getQuery();

        if ("OPTIONS".equals(method)) {
            exchange.getResponseHeaders().set("Allow", "GET, POST, DELETE, OPTIONS");
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }

        AuthManager.User user = getAuthenticatedUser(exchange);
        if (user == null) {
            sendJson(exchange, 401, errorJson("Please sign in to access your board."));
            return;
        }

        TaskManager manager = getBoardForUser(user);

        if ("/api/tasks".equals(path)) {
            if ("GET".equals(method)) {
                boolean pendingOnly = query != null && query.contains("filter=pending");
                List<Task> tasks = pendingOnly ? manager.getPendingTasks() : manager.getAllTasks();
                sendJson(exchange, 200, tasksToJson(tasks));
                return;
            }
            if ("POST".equals(method)) {
                String body = readBody(exchange.getRequestBody());
                String title = extractJsonStringField(body, "title");
                String status = extractJsonStringField(body, "status");
                String label = extractJsonStringField(body, "label");
                if (title == null || title.trim().isEmpty()) {
                    sendJson(exchange, 400, errorJson("Task description cannot be empty."));
                    return;
                }
                Task created = manager.addTask(title, status, label);
                sendJson(exchange, 201, taskToJson(created));
                return;
            }
            sendJson(exchange, 405, errorJson("Method not allowed."));
            return;
        }

        Matcher completeMatcher = COMPLETE_PATH_PATTERN.matcher(path);
        if (completeMatcher.matches()) {
            if (!"POST".equals(method)) {
                sendJson(exchange, 405, errorJson("Method not allowed."));
                return;
            }
            int id = Integer.parseInt(completeMatcher.group(1));
            TaskManager.MarkResult result = manager.markTaskCompleted(id);
            if (result == TaskManager.MarkResult.NOT_FOUND) {
                sendJson(exchange, 404, errorJson("Task #" + id + " not found."));
                return;
            }
            Task updated = manager.getTaskById(id);
            sendJson(exchange, 200, taskToJson(updated));
            return;
        }

        Matcher moveMatcher = MOVE_PATH_PATTERN.matcher(path);
        if (moveMatcher.matches()) {
            if (!"POST".equals(method)) {
                sendJson(exchange, 405, errorJson("Method not allowed."));
                return;
            }
            int id = Integer.parseInt(moveMatcher.group(1));
            String body = readBody(exchange.getRequestBody());
            String status = extractJsonStringField(body, "status");
            if (status == null || status.trim().isEmpty()) {
                sendJson(exchange, 400, errorJson("Target column status is required."));
                return;
            }
            Task moved = manager.moveTask(id, status);
            if (moved == null) {
                sendJson(exchange, 404, errorJson("Task #" + id + " not found."));
                return;
            }
            sendJson(exchange, 200, taskToJson(moved));
            return;
        }

        Matcher deleteMatcher = TASK_ID_PATH_PATTERN.matcher(path);
        if (deleteMatcher.matches()) {
            if (!"DELETE".equals(method)) {
                sendJson(exchange, 405, errorJson("Method not allowed."));
                return;
            }
            int id = Integer.parseInt(deleteMatcher.group(1));
            if (manager.deleteTask(id)) {
                sendJson(exchange, 200, "{\"deleted\":true,\"id\":" + id + "}");
            } else {
                sendJson(exchange, 404, errorJson("Task #" + id + " not found."));
            }
            return;
        }

        sendJson(exchange, 404, errorJson("Endpoint not found."));
    }

    private void handleStatic(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendText(exchange, 405, "Method Not Allowed", "text/plain; charset=utf-8");
            return;
        }

        String rawPath = exchange.getRequestURI().getPath();
        String relativePath = ("/".equals(rawPath) || rawPath.isEmpty())
                ? "index.html"
                : rawPath.substring(1);

        Path target = WEB_ROOT.resolve(relativePath).normalize();
        if (!target.startsWith(WEB_ROOT) || !Files.isRegularFile(target)) {
            sendText(exchange, 404, "404 Not Found", "text/plain; charset=utf-8");
            return;
        }

        byte[] content = Files.readAllBytes(target);
        exchange.getResponseHeaders().set("Content-Type", guessContentType(target));
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(content);
        }
    }

    private AuthManager.User getAuthenticatedUser(HttpExchange exchange) {
        return authManager.getUserForToken(getSessionToken(exchange));
    }

    private static String getSessionToken(HttpExchange exchange) {
        List<String> cookieHeaders = exchange.getRequestHeaders().get("Cookie");
        if (cookieHeaders == null) {
            return null;
        }
        for (String header : cookieHeaders) {
            String[] parts = header.split(";");
            for (String part : parts) {
                String trimmed = part.trim();
                int eq = trimmed.indexOf('=');
                if (eq > 0 && SESSION_COOKIE.equals(trimmed.substring(0, eq).trim())) {
                    return trimmed.substring(eq + 1).trim();
                }
            }
        }
        return null;
    }

    private static void setSessionCookie(HttpExchange exchange, String token) {
        exchange.getResponseHeaders().add("Set-Cookie",
                SESSION_COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Lax");
    }

    private static void clearSessionCookie(HttpExchange exchange) {
        exchange.getResponseHeaders().add("Set-Cookie",
                SESSION_COOKIE + "=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax");
    }

    private static String guessContentType(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        if (name.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (name.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (name.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        }
        if (name.endsWith(".json")) {
            return "application/json; charset=utf-8";
        }
        return "application/octet-stream";
    }

    private static String readBody(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[1024];
        int read;
        while ((read = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        sendText(exchange, status, json, "application/json; charset=utf-8");
    }

    private static void sendText(HttpExchange exchange, int status, String body, String contentType)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String userJson(AuthManager.User user) {
        return "{\"authenticated\":true"
                + ",\"username\":\"" + escapeJson(user.getUsername()) + "\""
                + ",\"displayName\":\"" + escapeJson(user.getDisplayName()) + "\"}";
    }

    private static String tasksToJson(List<Task> tasks) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < tasks.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(taskToJson(tasks.get(i)));
        }
        sb.append(']');
        return sb.toString();
    }

    private static String taskToJson(Task task) {
        return "{\"id\":" + task.getId()
                + ",\"title\":\"" + escapeJson(task.getTitle()) + "\""
                + ",\"completed\":" + task.isCompleted()
                + ",\"status\":\"" + escapeJson(task.getStatus()) + "\""
                + ",\"label\":\"" + escapeJson(task.getLabel()) + "\""
                + ",\"createdAt\":\"" + escapeJson(task.getCreatedAt().format(JSON_DATE_FORMAT)) + "\"}";
    }

    private static String errorJson(String message) {
        return "{\"error\":\"" + escapeJson(message) + "\"}";
    }

    private static String escapeJson(String value) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\':
                    sb.append("\\\\");
                    break;
                case '"':
                    sb.append("\\\"");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }

    private static String extractJsonStringField(String json, String fieldName) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        Pattern keyPattern = Pattern.compile("\"" + Pattern.quote(fieldName) + "\"\\s*:\\s*\"");
        Matcher matcher = keyPattern.matcher(json);
        if (!matcher.find()) {
            return null;
        }
        StringBuilder result = new StringBuilder();
        int i = matcher.end();
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char next = json.charAt(i + 1);
                switch (next) {
                    case '"':
                        result.append('"');
                        break;
                    case '\\':
                        result.append('\\');
                        break;
                    case '/':
                        result.append('/');
                        break;
                    case 'n':
                        result.append('\n');
                        break;
                    case 'r':
                        result.append('\r');
                        break;
                    case 't':
                        result.append('\t');
                        break;
                    default:
                        result.append(next);
                }
                i += 2;
            } else if (c == '"') {
                return result.toString();
            } else {
                result.append(c);
                i++;
            }
        }
        return null;
    }
}
