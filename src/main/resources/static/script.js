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
const reloginDialog = document.getElementById("relogin-dialog");
const reloginForm = document.getElementById("relogin-form");
const reloginUsername = document.getElementById("relogin-username");
const reloginPassword = document.getElementById("relogin-password");
const reloginError = document.getElementById("relogin-error");
const reloginBtn = document.getElementById("relogin-btn");
const reloginCancel = document.getElementById("relogin-cancel");

const TITLE_MAX = 200;
const DESCRIPTION_MAX = 10000;

// When editing, this holds the id of the note being edited
let editingId = null;
let currentPage = 0; // 0-based
// True while a save / delete / logout request is running. Stops duplicate requests.
let busy = false;
// Which pagination directions exist for the page on screen
let pageInfo = { hasPrevious: false, hasNext: false };
// Re-login dialog state. Nothing here (or in the form) is ever written to browser storage:
// the unsaved draft lives only in the page and is lost if the page is refreshed or closed.
let knownUsername = "";
let loginPending = false;
let reloginSucceeded = false;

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

// The one place that decides what is enabled. While a request is pending the draft is locked,
// so it cannot differ from what is being saved.
function updateControls() {
  [titleInput, descriptionInput, submitBtn, cancelBtn, logoutBtn, retryBtn]
    .forEach((el) => (el.disabled = busy));
  notesList.querySelectorAll("button").forEach((b) => (b.disabled = busy));
  prevBtn.disabled = busy || !pageInfo.hasPrevious;
  nextBtn.disabled = busy || !pageInfo.hasNext;
}

function setBusy(isBusy) {
  busy = isBusy;
  updateControls();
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
    errorText.textContent = error.kind === "unauthorized"
      ? "Your session expired. Sign in to load your notes."
      : error.message;
    errorBox.classList.remove("hidden");
    if (error.kind === "unauthorized") sessionExpired();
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
  pageInfo = { hasPrevious: data.hasPrevious, hasNext: data.hasNext };
  updateControls(); // newly drawn buttons must stay disabled if a save is still pending

  if (data.totalPages > 1 || currentPage > 0) {
    pageLabel.textContent = `Page ${data.page + 1} of ${Math.max(1, data.totalPages)}`;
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
    // Failed: keep what the user typed (and edit mode) so nothing is lost, and say what went wrong.
    let text = `Not saved: ${error.message}`;
    if (error.kind === "notfound") {
      text = "This note no longer exists. Cancel the edit and refresh the list.";
    } else if (error.kind === "unauthorized") {
      text = "Not saved: your session expired. Your draft is still here.";
    } else if (error.kind === "forbidden") {
      // Reloading would lose the draft, so just get a fresh security token instead.
      await Api.refreshCsrf().catch(() => {});
      text = "Not saved: the security token was out of date. Your draft is still here; save it again.";
    }
    submitBtn.textContent = originalLabel;
    setBusy(false);
    showMessage(text, true);
    if (error.kind === "unauthorized") sessionExpired();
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
    if (error.kind === "unauthorized") {
      showMessage("Not deleted: your session expired.", true);
      return sessionExpired();
    }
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
  if (busy) return;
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
    // Already signed out and the user asked to log out: the login page is what they want.
    if (error.kind === "unauthorized") return window.location.assign("/login.html");
    showMessage(`Could not log out: ${error.message}`, true);
  }
});

// ---------- session expired: sign in again without leaving the page ----------

function sessionExpired() {
  if (reloginDialog.open) return;
  reloginSucceeded = false;
  reloginError.classList.add("hidden");
  reloginPassword.value = "";
  if (knownUsername) reloginUsername.value = knownUsername;
  reloginDialog.showModal();
  (reloginUsername.value ? reloginPassword : reloginUsername).focus();
}

reloginForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (loginPending) return;
  loginPending = true;
  reloginBtn.disabled = true;
  reloginCancel.disabled = true;
  reloginBtn.textContent = "Signing in...";
  reloginError.classList.add("hidden");

  try {
    await Api.refreshCsrf(); // make sure there is a CSRF token to send with the login
    await Api.post("/api/auth/login", {
      form: { username: reloginUsername.value.trim(), password: reloginPassword.value },
    });
    // Login discards the old CSRF token. This request receives the new one and confirms the session.
    const me = await Api.get("/api/auth/me");
    showSignedInAs(me.username);
    reloginSucceeded = true;
  } catch (error) {
    reloginError.textContent = error.kind === "unauthorized"
      ? "Incorrect username or password."
      : error.message;
    reloginError.classList.remove("hidden");
  }

  reloginPassword.value = "";
  loginPending = false;
  reloginBtn.disabled = false;
  reloginCancel.disabled = false;
  reloginBtn.textContent = "Sign in";
  if (!reloginSucceeded) return;

  reloginDialog.close();
  // The failed save/delete is NOT repeated automatically: the user decides.
  const hasDraft = editingId !== null || titleInput.value || descriptionInput.value;
  showMessage(hasDraft
    ? `Signed in again. Your draft is still here: press "${submitBtn.textContent}" to save it.`
    : "Signed in again. Repeat your last action if needed.", false);
  loadNotes(); // reading the list again is safe; it does not touch the form
});

reloginCancel.addEventListener("click", () => reloginDialog.close());
// Escape key: not while a login request is running
reloginDialog.addEventListener("cancel", (event) => {
  if (loginPending) event.preventDefault();
});
reloginDialog.addEventListener("close", () => {
  reloginPassword.value = "";
  if (!reloginSucceeded) {
    showMessage("You are still signed out. Your draft is kept on this page but is not saved.", true);
  }
});

// ---------- start ----------

function showSignedInAs(username) {
  knownUsername = username;
  userLabel.textContent = `Signed in as ${username}`;
}

async function showUser() {
  try {
    const me = await Api.get("/api/auth/me");
    showSignedInAs(me.username);
  } catch (error) {
    if (error.kind === "unauthorized") sessionExpired();
    // other errors: the notes list will show its own error with a retry button
  }
}

showUser();
loadNotes();
