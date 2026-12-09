const API_URL = "/api/notes";
const PAGE_SIZE = 20;

const form = document.getElementById("note-form");
const titleInput = document.getElementById("title");
const descriptionInput = document.getElementById("description");
const submitBtn = document.getElementById("submit-btn");
const cancelBtn = document.getElementById("cancel-btn");
const notesList = document.getElementById("notes-list");
const emptyMessage = document.getElementById("empty-message");
const loadingMessage = document.getElementById("loading-message");
const errorBox = document.getElementById("error-box");
const errorText = document.getElementById("error-text");
const retryBtn = document.getElementById("retry-btn");
const messageBox = document.getElementById("message");
const pagination = document.getElementById("pagination");
const prevBtn = document.getElementById("prev-btn");
const nextBtn = document.getElementById("next-btn");
const pageLabel = document.getElementById("page-label");
const logoutBtn = document.getElementById("logout-btn");
const userLabel = document.getElementById("user-label");

const TITLE_MAX = 200;
const DESCRIPTION_MAX = 10000;

// When editing, this holds the id of the note being edited
let editingId = null;
let currentPage = 0; // 0-based
// True while a save / delete / logout request is running. Stops duplicate requests.
let busy = false;

// ---------- small UI helpers ----------

function showMessage(text, isError) {
  messageBox.textContent = text; // textContent: never interpreted as HTML
  messageBox.classList.toggle("error", Boolean(isError));
  messageBox.classList.remove("hidden");
}

function clearMessage() {
  messageBox.classList.add("hidden");
  messageBox.textContent = "";
}

let redirecting = false;
function sessionExpired() {
  if (redirecting) return;
  redirecting = true;
  window.location.assign("/login.html?expired=1");
}

// Disable or enable every button that changes data while a request is pending.
function setBusy(isBusy) {
  busy = isBusy;
  submitBtn.disabled = isBusy;
  logoutBtn.disabled = isBusy;
  notesList.querySelectorAll("button").forEach((b) => (b.disabled = isBusy));
}

// ---------- loading the list ----------

async function loadNotes() {
  loadingMessage.classList.remove("hidden");
  errorBox.classList.add("hidden");
  emptyMessage.classList.add("hidden");
  pagination.classList.add("hidden");
  notesList.replaceChildren();

  let data;
  try {
    data = await Api.get(`${API_URL}?page=${currentPage}&size=${PAGE_SIZE}`);
  } catch (error) {
    loadingMessage.classList.add("hidden");
    if (error.kind === "unauthorized") return sessionExpired();
    errorText.textContent = error.message;
    errorBox.classList.remove("hidden");
    return;
  }
  loadingMessage.classList.add("hidden");

  // The page we asked for no longer exists (for example the last note on it was deleted).
  if (data.items.length === 0 && currentPage > 0) {
    currentPage = Math.max(0, data.totalPages - 1);
    return loadNotes();
  }

  emptyMessage.classList.toggle("hidden", data.items.length > 0);
  data.items.forEach(renderNote);

  if (data.totalPages > 1 || currentPage > 0) {
    pageLabel.textContent = `Page ${data.page + 1} of ${Math.max(1, data.totalPages)}`;
    prevBtn.disabled = !data.hasPrevious;
    nextBtn.disabled = !data.hasNext;
    pagination.classList.remove("hidden");
  }
}

function renderNote(note) {
  const div = document.createElement("div");
  div.className = "note";

  const title = document.createElement("h3");
  title.textContent = note.title;

  const description = document.createElement("p");
  description.textContent = note.description;

  const actions = document.createElement("div");
  actions.className = "note-actions";

  const editBtn = document.createElement("button");
  editBtn.textContent = "Edit";
  editBtn.className = "secondary";
  editBtn.onclick = () => startEdit(note);

  const deleteBtn = document.createElement("button");
  deleteBtn.textContent = "Delete";
  deleteBtn.className = "danger";
  deleteBtn.onclick = () => deleteNote(note.id, deleteBtn);

  actions.append(editBtn, deleteBtn);
  div.append(title, description, actions);
  notesList.appendChild(div);
}

// ---------- add / edit ----------

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (busy) return; // a request is already running

  const note = {
    title: titleInput.value.trim(),
    description: descriptionInput.value.trim(),
  };
  if (!note.title) {
    showMessage("Title is required.", true);
    return;
  }
  if (note.title.length > TITLE_MAX) {
    showMessage(`Title must be at most ${TITLE_MAX} characters.`, true);
    return;
  }
  if (note.description.length > DESCRIPTION_MAX) {
    showMessage(`Description must be at most ${DESCRIPTION_MAX} characters.`, true);
    return;
  }

  const wasEditing = editingId !== null;
  const originalLabel = submitBtn.textContent;
  clearMessage();
  setBusy(true);
  submitBtn.textContent = "Saving...";

  try {
    if (wasEditing) {
      await Api.put(`${API_URL}/${editingId}`, { json: note });
    } else {
      await Api.post(API_URL, { json: note });
    }
  } catch (error) {
    // Failed: keep what the user typed so nothing is lost, and say what went wrong.
    submitBtn.textContent = originalLabel;
    setBusy(false);
    if (error.kind === "unauthorized") return sessionExpired();
    showMessage(error.kind === "notfound"
      ? "This note no longer exists. Cancel the edit and refresh the list."
      : `Not saved: ${error.message}`, true);
    return;
  }

  // Success: only now do we clear the form and show success.
  resetForm();
  if (!wasEditing) currentPage = 0; // newest notes are on the first page
  setBusy(false);
  showMessage(wasEditing ? "Note updated." : "Note added.", false);
  loadNotes();
});

// Put a note's values into the form for editing
function startEdit(note) {
  if (busy) return;
  editingId = note.id;
  titleInput.value = note.title;
  descriptionInput.value = note.description;
  submitBtn.textContent = "Update Note";
  cancelBtn.classList.remove("hidden");
  clearMessage();
  window.scrollTo({ top: 0 });
}

// ---------- delete ----------

async function deleteNote(id, button) {
  if (busy) return;
  if (!confirm("Delete this note?")) return;

  clearMessage();
  setBusy(true);
  button.textContent = "Deleting...";
  try {
    await Api.delete(`${API_URL}/${id}`);
  } catch (error) {
    button.textContent = "Delete";
    setBusy(false);
    if (error.kind === "unauthorized") return sessionExpired();
    if (error.kind === "notfound") {
      showMessage("That note was already deleted.", true);
      loadNotes();
    } else {
      showMessage(`Not deleted: ${error.message}`, true);
    }
    return;
  }
  if (editingId === id) resetForm();
  setBusy(false);
  showMessage("Note deleted.", false);
  loadNotes();
}

// Clear the form and go back to "Add" mode
function resetForm() {
  editingId = null;
  form.reset();
  submitBtn.textContent = "Add Note";
  cancelBtn.classList.add("hidden");
}

cancelBtn.addEventListener("click", () => {
  resetForm();
  clearMessage();
});

// ---------- pagination, retry, logout ----------

prevBtn.addEventListener("click", () => {
  if (currentPage > 0) {
    currentPage -= 1;
    loadNotes();
  }
});
nextBtn.addEventListener("click", () => {
  currentPage += 1;
  loadNotes();
});
retryBtn.addEventListener("click", loadNotes);

logoutBtn.addEventListener("click", async () => {
  if (busy) return;
  setBusy(true);
  logoutBtn.textContent = "Logging out...";
  try {
    await Api.post("/api/auth/logout");
    window.location.assign("/login.html");
    return;
  } catch (error) {
    logoutBtn.textContent = "Log out";
    setBusy(false);
    if (error.kind === "unauthorized") return sessionExpired();
    showMessage(`Could not log out: ${error.message}`, true);
  }
});

// ---------- start ----------

async function showUser() {
  try {
    const me = await Api.get("/api/auth/me");
    userLabel.textContent = `Signed in as ${me.username}`;
  } catch (error) {
    if (error.kind === "unauthorized") sessionExpired();
    // other errors: the notes list will show its own error with a retry button
  }
}

showUser();
loadNotes();
