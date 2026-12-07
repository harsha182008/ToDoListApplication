package todolist;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Manages CRUD operations, board column moves, and file persistence for tasks.
 */
public class TaskManager {

    public enum MarkResult {
        COMPLETED,
        ALREADY_COMPLETED,
        NOT_FOUND
    }

    private final List<Task> tasks = new ArrayList<>();
    private final Path storagePath;
    private int nextId = 1;

    public TaskManager(Path storagePath) {
        this.storagePath = storagePath;
        loadTasks();
    }

    public synchronized Task addTask(String title) {
        return addTask(title, Task.STATUS_TODO, Task.DEFAULT_LABEL);
    }

    public synchronized Task addTask(String title, String status, String label) {
        String normalizedStatus = Task.normalizeStatus(status, false);
        boolean completed = Task.STATUS_DONE.equals(normalizedStatus);
        Task task = new Task(nextId++, title, completed, LocalDateTime.now(), normalizedStatus, label);
        tasks.add(task);
        saveTasks();
        return task;
    }

    public synchronized List<Task> getPendingTasks() {
        List<Task> pending = new ArrayList<>();
        for (Task task : tasks) {
            if (!task.isCompleted()) {
                pending.add(task);
            }
        }
        return pending;
    }

    public synchronized List<Task> getAllTasks() {
        return Collections.unmodifiableList(new ArrayList<>(tasks));
    }

    public synchronized Task getTaskById(int id) {
        for (Task task : tasks) {
            if (task.getId() == id) {
                return task;
            }
        }
        return null;
    }

    public synchronized MarkResult markTaskCompleted(int id) {
        for (Task task : tasks) {
            if (task.getId() == id) {
                if (task.isCompleted()) {
                    return MarkResult.ALREADY_COMPLETED;
                }
                task.setCompleted(true);
                saveTasks();
                return MarkResult.COMPLETED;
            }
        }
        return MarkResult.NOT_FOUND;
    }

    public synchronized Task moveTask(int id, String newStatus) {
        Task task = getTaskById(id);
        if (task == null) {
            return null;
        }
        task.setStatus(newStatus);
        saveTasks();
        return task;
    }

    public synchronized boolean deleteTask(int id) {
        Iterator<Task> iterator = tasks.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getId() == id) {
                iterator.remove();
                saveTasks();
                return true;
            }
        }
        return false;
    }

    private void loadTasks() {
        tasks.clear();
        nextId = 1;
        if (storagePath == null || !Files.exists(storagePath)) {
            return;
        }
        try (BufferedReader reader = Files.newBufferedReader(storagePath, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                Task task = Task.fromFileLine(line);
                if (task != null) {
                    tasks.add(task);
                    if (task.getId() >= nextId) {
                        nextId = task.getId() + 1;
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not load saved tasks: " + e.getMessage());
        }
    }

    private void saveTasks() {
        if (storagePath == null) {
            return;
        }
        try {
            Path parent = storagePath.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            try (BufferedWriter writer = Files.newBufferedWriter(storagePath, StandardCharsets.UTF_8)) {
                for (Task task : tasks) {
                    writer.write(task.toFileLine());
                    writer.newLine();
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not save tasks: " + e.getMessage());
        }
    }
}
