# Java To-Do List Application (Console + Trello-Style Web App)

A Java mini project for managing daily tasks, featuring both a **console application** and a **Trello-style Kanban web workspace** with **Sign Up / Sign In / Logout** using Java's built-in HTTP server (`com.sun.net.httpserver.HttpServer`) and file-based persistence.

## Features
- **User Accounts & Session Auth:** Sign Up, Sign In, and Logout with salted SHA-256 password hashing and `HttpOnly` session cookies (`data/users.txt`)
- **Per-User Kanban Board:** Each user gets a private board saved to `data/tasks_<username>.txt`
- **Trello-Style Columns:** Organize cards across **To Do**, **In Progress**, and **Done** with drag-and-drop or quick action buttons
- **Labels & Filtering:** Tag cards (`General`, `Work`, `Study`, `Urgent`), filter by **Pending Only** or **All Lists**, and search cards live
- **Board Themes:** Switch between Trello Blue, Ocean Teal, Sunset Violet, and Dark Slate

## Project Structure
```text
ToDoListApplication/
├── README.md
├── web/
│   ├── index.html
│   ├── styles.css
│   └── app.js
└── src/
    └── todolist/
        ├── AuthManager.java
        ├── Main.java
        ├── Task.java
        ├── TaskManager.java
        └── WebServer.java
```

## How to Compile

Requires Java (JDK 8 or higher). From inside `ToDoListApplication`:

```bat
if not exist out mkdir out
javac -d out src\todolist\*.java
```

## Run as a Website

```bat
java -cp out todolist.WebServer
```

Then open **http://localhost:8080** in your browser. *(Optional custom port: `java -cp out todolist.WebServer 9090`.)*

## Run in Console Mode

```bat
java -cp out todolist.Main
```
