package todolist;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Represents a single task card in the To-Do List / Kanban board.
 */
public class Task {
    public static final String STATUS_TODO = "todo";
    public static final String STATUS_IN_PROGRESS = "in_progress";
    public static final String STATUS_DONE = "done";
    public static final String DEFAULT_LABEL = "General";

    private static final DateTimeFormatter DISPLAY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final int id;
    private String title;
    private boolean completed;
    private String status;
    private String label;
    private final LocalDateTime createdAt;

    public Task(int id, String title) {
        this(id, title, false, LocalDateTime.now(), STATUS_TODO, DEFAULT_LABEL);
    }

    public Task(int id, String title, boolean completed, LocalDateTime createdAt) {
        this(id, title, completed, createdAt,
                completed ? STATUS_DONE : STATUS_TODO, DEFAULT_LABEL);
    }

    public Task(int id, String title, boolean completed, LocalDateTime createdAt,
                String status, String label) {
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("Task title cannot be empty.");
        }
        this.id = id;
        this.title = title.trim();
        this.status = normalizeStatus(status, completed);
        this.completed = STATUS_DONE.equals(this.status);
        this.label = normalizeLabel(label);
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
    }

    public static String normalizeStatus(String rawStatus, boolean completedFallback) {
        if (rawStatus == null) {
            return completedFallback ? STATUS_DONE : STATUS_TODO;
        }
        String s = rawStatus.trim().toLowerCase();
        if (STATUS_DONE.equals(s)) {
            return STATUS_DONE;
        }
        if (STATUS_IN_PROGRESS.equals(s)) {
            return STATUS_IN_PROGRESS;
        }
        if (STATUS_TODO.equals(s)) {
            return STATUS_TODO;
        }
        return completedFallback ? STATUS_DONE : STATUS_TODO;
    }

    public static String normalizeLabel(String rawLabel) {
        if (rawLabel == null || rawLabel.trim().isEmpty()) {
            return DEFAULT_LABEL;
        }
        String clean = rawLabel.trim().replace("\r", " ").replace("\n", " ");
        return clean.length() > 24 ? clean.substring(0, 24) : clean;
    }

    public int getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("Task title cannot be empty.");
        }
        this.title = title.trim();
    }

    public boolean isCompleted() {
        return completed;
    }

    public void setCompleted(boolean completed) {
        this.completed = completed;
        if (completed) {
            this.status = STATUS_DONE;
        } else if (STATUS_DONE.equals(this.status)) {
            this.status = STATUS_TODO;
        }
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = normalizeStatus(status, this.completed);
        this.completed = STATUS_DONE.equals(this.status);
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = normalizeLabel(label);
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String toFileLine() {
        return id + "|" + completed + "|" + createdAt.toString()
                + "|" + status + "|" + escape(label) + "|" + escape(title);
    }

    public static Task fromFileLine(String line) {
        if (line == null || line.trim().isEmpty()) {
            return null;
        }
        String[] parts = line.split("\\|", 6);
        try {
            if (parts.length == 6) {
                int id = Integer.parseInt(parts[0].trim());
                boolean completed = Boolean.parseBoolean(parts[1].trim());
                LocalDateTime createdAt = LocalDateTime.parse(parts[2].trim());
                String status = parts[3].trim();
                String label = unescape(parts[4]);
                String title = unescape(parts[5]);
                return new Task(id, title, completed, createdAt, status, label);
            }
            // Legacy 4-field format fallback
            String[] legacy = line.split("\\|", 4);
            if (legacy.length == 4) {
                int id = Integer.parseInt(legacy[0].trim());
                boolean completed = Boolean.parseBoolean(legacy[1].trim());
                LocalDateTime createdAt = LocalDateTime.parse(legacy[2].trim());
                String title = unescape(legacy[3]);
                return new Task(id, title, completed, createdAt);
            }
            return null;
        } catch (RuntimeException e) {
            return null;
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

    @Override
    public String toString() {
        String badge = completed ? "[Done]" : "[Pending]";
        return String.format("#%-3d %-9s %s (Added: %s)",
                id, badge, title, createdAt.format(DISPLAY_FORMAT));
    }
}
