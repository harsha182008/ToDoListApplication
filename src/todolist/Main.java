package todolist;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Scanner;

/**
 * Console entry point for the To-Do List Application.
 */
public class Main {
    private static final Path DEFAULT_STORAGE = Paths.get("tasks.txt");

    public static void main(String[] args) {
        TaskManager manager = new TaskManager(DEFAULT_STORAGE);
        Scanner scanner = new Scanner(System.in);

        System.out.println("=========================================");
        System.out.println("       JAVA TO-DO LIST APPLICATION       ");
        System.out.println("=========================================");

        boolean running = true;
        while (running) {
            printMenu();
            int choice = readInt(scanner, "Choose an option (1-6): ");

            switch (choice) {
                case 1:
                    handleAddTask(scanner, manager);
                    break;
                case 2:
                    handleViewPendingTasks(manager);
                    break;
                case 3:
                    handleViewAllTasks(manager);
                    break;
                case 4:
                    handleMarkCompleted(scanner, manager);
                    break;
                case 5:
                    handleDeleteTask(scanner, manager);
                    break;
                case 6:
                    running = false;
                    System.out.println("Goodbye! Your tasks are saved in " + DEFAULT_STORAGE.toAbsolutePath());
                    break;
                default:
                    System.out.println("Invalid option. Please choose a number from 1 to 6.");
            }
        }

        scanner.close();
    }

    private static void printMenu() {
        System.out.println();
        System.out.println("1. Add a new task");
        System.out.println("2. View pending tasks");
        System.out.println("3. View all tasks");
        System.out.println("4. Mark a task as completed");
        System.out.println("5. Delete a task");
        System.out.println("6. Exit");
    }

    private static void handleAddTask(Scanner scanner, TaskManager manager) {
        System.out.print("Enter task description: ");
        String title = scanner.nextLine().trim();
        if (title.isEmpty()) {
            System.out.println("Task description cannot be empty.");
            return;
        }
        Task created = manager.addTask(title);
        System.out.println("Task added: " + created);
    }

    private static void handleViewPendingTasks(TaskManager manager) {
        List<Task> pending = manager.getPendingTasks();
        System.out.println("\n--- Pending Tasks ---");
        if (pending.isEmpty()) {
            System.out.println("No pending tasks! You're all caught up.");
            return;
        }
        for (Task task : pending) {
            System.out.println(task);
        }
    }

    private static void handleViewAllTasks(TaskManager manager) {
        List<Task> all = manager.getAllTasks();
        System.out.println("\n--- All Tasks ---");
        if (all.isEmpty()) {
            System.out.println("No tasks found.");
            return;
        }
        for (Task task : all) {
            System.out.println(task);
        }
    }

    private static void handleMarkCompleted(Scanner scanner, TaskManager manager) {
        List<Task> pending = manager.getPendingTasks();
        if (pending.isEmpty()) {
            System.out.println("There are no pending tasks to mark as completed.");
            return;
        }
        handleViewPendingTasks(manager);
        int id = readInt(scanner, "Enter the task ID (#) to mark as completed: ");
        TaskManager.MarkResult result = manager.markTaskCompleted(id);
        switch (result) {
            case COMPLETED:
                System.out.println("Task #" + id + " marked as completed.");
                break;
            case ALREADY_COMPLETED:
                System.out.println("Task #" + id + " is already completed.");
                break;
            case NOT_FOUND:
                System.out.println("Task #" + id + " not found.");
                break;
        }
    }

    private static void handleDeleteTask(Scanner scanner, TaskManager manager) {
        List<Task> all = manager.getAllTasks();
        if (all.isEmpty()) {
            System.out.println("There are no tasks to delete.");
            return;
        }
        handleViewAllTasks(manager);
        int id = readInt(scanner, "Enter the task ID (#) to delete: ");
        if (manager.deleteTask(id)) {
            System.out.println("Task #" + id + " deleted.");
        } else {
            System.out.println("Task #" + id + " not found.");
        }
    }

    private static int readInt(Scanner scanner, String prompt) {
        while (true) {
            System.out.print(prompt);
            String input = scanner.nextLine().trim();
            try {
                return Integer.parseInt(input);
            } catch (NumberFormatException e) {
                System.out.println("Please enter a valid number.");
            }
        }
    }
}
