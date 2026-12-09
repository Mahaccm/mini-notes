const API_URL = "/api/notes";

const form = document.getElementById("note-form");
const titleInput = document.getElementById("title");
const descriptionInput = document.getElementById("description");
const submitBtn = document.getElementById("submit-btn");
const cancelBtn = document.getElementById("cancel-btn");
const notesList = document.getElementById("notes-list");
const emptyMessage = document.getElementById("empty-message");

// When editing, this holds the id of the note being edited
let editingId = null;

// Load and show all notes
async function loadNotes() {
  console.log("[FRONTEND] GET /api/notes -> asking backend for all notes");
  const response = await fetch(API_URL);
  const notes = await response.json();
  console.log(`[FRONTEND] Backend replied ${response.status} with ${notes.length} note(s):`, notes);

  notesList.innerHTML = "";
  emptyMessage.classList.toggle("hidden", notes.length > 0);

  notes.forEach((note) => {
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
    deleteBtn.onclick = () => deleteNote(note.id);

    actions.append(editBtn, deleteBtn);
    div.append(title, description, actions);
    notesList.appendChild(div);
  });
}

// Add a new note, or save changes to the note being edited
form.addEventListener("submit", async (event) => {
  event.preventDefault();

  const note = {
    title: titleInput.value.trim(),
    description: descriptionInput.value.trim(),
  };
  if (!note.title) return;

  const url = editingId ? `${API_URL}/${editingId}` : API_URL;
  const method = editingId ? "PUT" : "POST";

  console.log(`[FRONTEND] ${method} ${url} -> sending to backend:`, note);
  const response = await fetch(url, {
    method: method,
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(note),
  });

  console.log(`[FRONTEND] Backend replied with status ${response.status}`);
  if (!response.ok) {
    const data = await response.json();
    alert(data.error || "Something went wrong");
    return;
  }

  resetForm();
  loadNotes();
});

// Put a note's values into the form for editing
function startEdit(note) {
  editingId = note.id;
  titleInput.value = note.title;
  descriptionInput.value = note.description;
  submitBtn.textContent = "Update Note";
  cancelBtn.classList.remove("hidden");
  window.scrollTo({ top: 0 });
}

// Delete a note
async function deleteNote(id) {
  if (!confirm("Delete this note?")) return;
  console.log(`[FRONTEND] DELETE ${API_URL}/${id} -> asking backend to delete`);
  const response = await fetch(`${API_URL}/${id}`, { method: "DELETE" });
  console.log(`[FRONTEND] Backend replied with status ${response.status}`);
  if (editingId === id) resetForm();
  loadNotes();
}

// Clear the form and go back to "Add" mode
function resetForm() {
  editingId = null;
  form.reset();
  submitBtn.textContent = "Add Note";
  cancelBtn.classList.add("hidden");
}

cancelBtn.addEventListener("click", resetForm);

loadNotes();
