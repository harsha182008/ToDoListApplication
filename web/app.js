// Auth elements
const authView = document.getElementById("auth-view");
const boardView = document.getElementById("board-view");
const tabSignIn = document.getElementById("tab-signin");
const tabSignUp = document.getElementById("tab-signup");
const authForm = document.getElementById("auth-form");
const authUsername = document.getElementById("auth-username");
const authDisplayName = document.getElementById("auth-displayname");
const displayNameField = document.getElementById("display-name-field");
const authPassword = document.getElementById("auth-password");
const authSubmitBtn = document.getElementById("auth-submit-btn");
const authError = document.getElementById("auth-error");
const authHint = document.getElementById("auth-hint");

// Workspace elements
const boardTitle = document.getElementById("board-title");
const userAvatar = document.getElementById("user-avatar");
const userDisplayName = document.getElementById("user-display-name");
const userUsername = document.getElementById("user-username");
const logoutBtn = document.getElementById("logout-btn");
const searchInput = document.getElementById("search-input");
const progressText = document.getElementById("progress-text");
const progressBar = document.getElementById("progress-bar");
const quickAddForm = document.getElementById("quick-add-form");
const quickTaskInput = document.getElementById("quick-task-input");
const quickLabelSelect = document.getElementById("quick-label-select");
const columnDone = document.getElementById("column-done");
const toastEl = document.getElementById("toast");

const colContainers = {
    todo: document.getElementById("col-todo"),
    in_progress: document.getElementById("col-in_progress"),
    done: document.getElementById("col-done")
};

const colCounts = {
    todo: document.getElementById("count-todo"),
    in_progress: document.getElementById("count-in_progress"),
    done: document.getElementById("count-done")
};

let authMode = "signin";
let currentUser = null;
let allTasks = [];
let viewFilter = "all"; // "all" | "pending"
let searchQuery = "";
let draggedTaskId = null;
let toastTimer = null;

function showToast(message, isError = false) {
    toastEl.textContent = message;
    toastEl.className = isError ? "toast error" : "toast";
    toastEl.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
        toastEl.hidden = true;
    }, 2800);
}

function showAuthError(message) {
    if (!message) {
        authError.hidden = true;
        authError.textContent = "";
        return;
    }
    authError.textContent = message;
    authError.hidden = false;
}

function setAuthMode(mode) {
    authMode = mode;
    const isSignUp = mode === "signup";
    tabSignIn.classList.toggle("active", !isSignUp);
    tabSignUp.classList.toggle("active", isSignUp);
    tabSignIn.setAttribute("aria-selected", String(!isSignUp));
    tabSignUp.setAttribute("aria-selected", String(isSignUp));
    displayNameField.hidden = !isSignUp;
    authSubmitBtn.textContent = isSignUp ? "Create Account & Open Board" : "Sign In to Board";
    authHint.innerHTML = isSignUp
        ? "Already have an account? Switch to <strong>Sign In</strong>."
        : "New here? Switch to <strong>Sign Up</strong> to create your personal board.";
    showAuthError("");
}

function initBackgroundTheme() {
    const saved = localStorage.getItem("taskflow-bg") || "trello-blue";
    applyBoardBackground(saved);
    document.querySelectorAll(".swatch").forEach((btn) => {
        btn.addEventListener("click", () => applyBoardBackground(btn.dataset.bg));
    });
}

function applyBoardBackground(bgKey) {
    document.body.setAttribute("data-board-bg", bgKey);
    localStorage.setItem("taskflow-bg", bgKey);
    document.querySelectorAll(".swatch").forEach((btn) => {
        btn.classList.toggle("active", btn.dataset.bg === bgKey);
    });
}

async function apiJson(url, options = {}) {
    const response = await fetch(url, options);
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
        const err = new Error(data.error || "Request failed.");
        err.status = response.status;
        throw err;
    }
    return data;
}

function showAuthScreen() {
    currentUser = null;
    allTasks = [];
    boardView.hidden = true;
    authView.hidden = false;
    authPassword.value = "";
    showAuthError("");
}

function showBoardScreen(user) {
    currentUser = user;
    authView.hidden = true;
    boardView.hidden = false;
    userDisplayName.textContent = user.displayName;
    userUsername.textContent = `@${user.username}`;
    userAvatar.textContent = (user.displayName || user.username).charAt(0).toUpperCase();
    boardTitle.textContent = `${user.displayName}'s To-Do Board`;
}

async function checkSession() {
    try {
        const user = await apiJson("/api/auth/me");
        showBoardScreen(user);
        await loadTasks();
    } catch {
        showAuthScreen();
    }
}

async function loadTasks() {
    try {
        allTasks = await apiJson("/api/tasks");
        renderBoard();
    } catch (err) {
        if (err.status === 401) {
            showAuthScreen();
        } else {
            showToast(err.message, true);
        }
    }
}

async function createCard(title, status, label) {
    const trimmed = title.trim();
    if (!trimmed) {
        showToast("Task title cannot be empty.", true);
        return false;
    }
    try {
        const created = await apiJson("/api/tasks", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ title: trimmed, status, label })
        });
        await loadTasks();
        showToast(`Added card #${created.id}.`);
        return true;
    } catch (err) {
        if (err.status === 401) {
            showAuthScreen();
        } else {
            showToast(err.message, true);
        }
        return false;
    }
}

async function moveCard(id, targetStatus) {
    try {
        await apiJson(`/api/tasks/${id}/move`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ status: targetStatus })
        });
        await loadTasks();
        const labelMap = { todo: "To Do", in_progress: "In Progress", done: "Done" };
        showToast(`Moved #${id} to ${labelMap[targetStatus] || targetStatus}.`);
    } catch (err) {
        if (err.status === 401) {
            showAuthScreen();
        } else {
            showToast(err.message, true);
        }
    }
}

async function completeCard(id) {
    try {
        await apiJson(`/api/tasks/${id}/complete`, { method: "POST" });
        await loadTasks();
        showToast(`Task #${id} marked as completed!`);
    } catch (err) {
        if (err.status === 401) {
            showAuthScreen();
        } else {
            showToast(err.message, true);
        }
    }
}

async function deleteCard(id) {
    try {
        await apiJson(`/api/tasks/${id}`, { method: "DELETE" });
        await loadTasks();
        showToast(`Deleted task #${id}.`);
    } catch (err) {
        if (err.status === 401) {
            showAuthScreen();
        } else {
            showToast(err.message, true);
        }
    }
}

function labelClass(label) {
    const normalized = (label || "general").trim().toLowerCase();
    if (normalized === "work") return "label-work";
    if (normalized === "study") return "label-study";
    if (normalized === "urgent") return "label-urgent";
    return "label-general";
}

function buildCardElement(task) {
    const card = document.createElement("article");
    card.className = task.completed ? "task-card is-done" : "task-card";
    card.draggable = true;
    card.dataset.taskId = String(task.id);

    card.addEventListener("dragstart", (e) => {
        draggedTaskId = task.id;
        card.classList.add("dragging");
        if (e.dataTransfer) {
            e.dataTransfer.effectAllowed = "move";
            e.dataTransfer.setData("text/plain", String(task.id));
        }
    });

    card.addEventListener("dragend", () => {
        draggedTaskId = null;
        card.classList.remove("dragging");
        document.querySelectorAll(".board-column").forEach((col) => col.classList.remove("drag-over"));
    });

    const top = document.createElement("div");
    top.className = "card-top";

    const chip = document.createElement("span");
    chip.className = `label-chip ${labelClass(task.label)}`;
    chip.textContent = task.label || "General";

    const idSpan = document.createElement("span");
    idSpan.className = "card-id";
    idSpan.textContent = `#${task.id}`;

    top.append(chip, idSpan);

    const title = document.createElement("div");
    title.className = "card-title";
    title.textContent = task.title;

    const footer = document.createElement("div");
    footer.className = "card-footer";

    const dateSpan = document.createElement("span");
    dateSpan.className = "card-date";
    dateSpan.textContent = task.createdAt;

    const actions = document.createElement("div");
    actions.className = "card-actions";

    if (task.status === "todo") {
        const startBtn = document.createElement("button");
        startBtn.type = "button";
        startBtn.className = "card-btn btn-move";
        startBtn.textContent = "Start";
        startBtn.addEventListener("click", () => moveCard(task.id, "in_progress"));
        actions.appendChild(startBtn);

        const doneBtn = document.createElement("button");
        doneBtn.type = "button";
        doneBtn.className = "card-btn btn-done";
        doneBtn.textContent = "Done";
        doneBtn.addEventListener("click", () => completeCard(task.id));
        actions.appendChild(doneBtn);
    } else if (task.status === "in_progress") {
        const backBtn = document.createElement("button");
        backBtn.type = "button";
        backBtn.className = "card-btn btn-move";
        backBtn.textContent = "To Do";
        backBtn.addEventListener("click", () => moveCard(task.id, "todo"));
        actions.appendChild(backBtn);

        const doneBtn = document.createElement("button");
        doneBtn.type = "button";
        doneBtn.className = "card-btn btn-done";
        doneBtn.textContent = "Done";
        doneBtn.addEventListener("click", () => completeCard(task.id));
        actions.appendChild(doneBtn);
    } else {
        const reopenBtn = document.createElement("button");
        reopenBtn.type = "button";
        reopenBtn.className = "card-btn btn-move";
        reopenBtn.textContent = "Reopen";
        reopenBtn.addEventListener("click", () => moveCard(task.id, "todo"));
        actions.appendChild(reopenBtn);
    }

    const delBtn = document.createElement("button");
    delBtn.type = "button";
    delBtn.className = "card-btn btn-del";
    delBtn.textContent = "Delete";
    delBtn.addEventListener("click", () => deleteCard(task.id));
    actions.appendChild(delBtn);

    footer.append(dateSpan, actions);
    card.append(top, title, footer);
    return card;
}

function renderBoard() {
    const doneCount = allTasks.filter((t) => t.completed).length;
    const total = allTasks.length;
    const pct = total === 0 ? 0 : Math.round((doneCount / total) * 100);
    progressText.textContent = `${doneCount} / ${total} Done`;
    progressBar.style.width = `${pct}%`;

    columnDone.hidden = viewFilter === "pending";

    const query = searchQuery.trim().toLowerCase();
    const filtered = query
        ? allTasks.filter((t) =>
            t.title.toLowerCase().includes(query) ||
            (t.label || "").toLowerCase().includes(query))
        : allTasks;

    const groups = { todo: [], in_progress: [], done: [] };
    for (const task of filtered) {
        const status = groups[task.status] ? task.status : (task.completed ? "done" : "todo");
        groups[status].push(task);
    }

    for (const status of ["todo", "in_progress", "done"]) {
        const container = colContainers[status];
        const items = groups[status];
        colCounts[status].textContent = String(items.length);
        container.innerHTML = "";

        if (items.length === 0) {
            const empty = document.createElement("div");
            empty.className = "col-empty";
            empty.textContent = query
                ? "No matching cards."
                : (status === "done" ? "Drag cards here or click Done." : "No cards yet. Drop or add one!");
            container.appendChild(empty);
            continue;
        }

        for (const task of items) {
            container.appendChild(buildCardElement(task));
        }
    }
}

// Auth listeners
tabSignIn.addEventListener("click", () => setAuthMode("signin"));
tabSignUp.addEventListener("click", () => setAuthMode("signup"));

authForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    showAuthError("");

    const username = authUsername.value.trim();
    const password = authPassword.value;
    const displayName = authDisplayName.value.trim();

    try {
        const endpoint = authMode === "signup" ? "/api/auth/signup" : "/api/auth/signin";
        const payload = authMode === "signup"
            ? { username, displayName, password }
            : { username, password };

        const user = await apiJson(endpoint, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload)
        });

        showBoardScreen(user);
        await loadTasks();
        showToast(`Welcome, ${user.displayName}!`);
    } catch (err) {
        showAuthError(err.message);
    }
});

logoutBtn.addEventListener("click", async () => {
    try {
        await apiJson("/api/auth/logout", { method: "POST" });
    } catch {
        // Ignore network errors on logout and return to sign-in view
    }
    showAuthScreen();
    showToast("You have signed out.");
});

// Quick add bar
quickAddForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const ok = await createCard(quickTaskInput.value, "todo", quickLabelSelect.value);
    if (ok) {
        quickTaskInput.value = "";
    }
});

// Filter pills & search
document.querySelectorAll(".pill-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
        document.querySelectorAll(".pill-btn").forEach((b) => b.classList.remove("active"));
        btn.classList.add("active");
        viewFilter = btn.dataset.viewFilter;
        renderBoard();
    });
});

searchInput.addEventListener("input", () => {
    searchQuery = searchInput.value;
    renderBoard();
});

// Column inline card composers
document.querySelectorAll("[data-open-col]").forEach((btn) => {
    btn.addEventListener("click", () => {
        const col = btn.dataset.openCol;
        btn.hidden = true;
        document.getElementById(`composer-${col}`).hidden = false;
        document.getElementById(`input-${col}`).focus();
    });
});

document.querySelectorAll("[data-cancel-col]").forEach((btn) => {
    btn.addEventListener("click", () => {
        const col = btn.dataset.cancelCol;
        document.getElementById(`composer-${col}`).hidden = true;
        document.getElementById(`input-${col}`).value = "";
        document.querySelector(`[data-open-col="${col}"]`).hidden = false;
    });
});

document.querySelectorAll("[data-submit-col]").forEach((btn) => {
    btn.addEventListener("click", async () => {
        const col = btn.dataset.submitCol;
        const input = document.getElementById(`input-${col}`);
        const label = document.getElementById(`label-${col}`).value;
        const ok = await createCard(input.value, col, label);
        if (ok) {
            input.value = "";
            document.getElementById(`composer-${col}`).hidden = true;
            document.querySelector(`[data-open-col="${col}"]`).hidden = false;
        }
    });
});

for (const col of ["todo", "in_progress"]) {
    const textarea = document.getElementById(`input-${col}`);
    textarea.addEventListener("keydown", async (e) => {
        if (e.key === "Enter" && !e.shiftKey) {
            e.preventDefault();
            document.querySelector(`[data-submit-col="${col}"]`).click();
        }
    });
}

// Drag & Drop between Trello columns
document.querySelectorAll(".board-column").forEach((column) => {
    const targetStatus = column.dataset.status;

    column.addEventListener("dragover", (e) => {
        e.preventDefault();
        column.classList.add("drag-over");
    });

    column.addEventListener("dragleave", (e) => {
        if (!column.contains(e.relatedTarget)) {
            column.classList.remove("drag-over");
        }
    });

    column.addEventListener("drop", async (e) => {
        e.preventDefault();
        column.classList.remove("drag-over");
        const fallbackId = e.dataTransfer ? Number(e.dataTransfer.getData("text/plain")) : null;
        const taskId = draggedTaskId || fallbackId;
        if (!taskId) return;

        const existing = allTasks.find((t) => t.id === taskId);
        if (existing && existing.status === targetStatus) return;

        await moveCard(taskId, targetStatus);
    });
});

initBackgroundTheme();
checkSession();
